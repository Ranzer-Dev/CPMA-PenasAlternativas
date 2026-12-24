---
assunto: tipos de data e hora, minutos por turno, validacoes da jornada, fuso e resumo de cumprimento
leia-quando: vai mexer em registro de trabalho (folha de ponto), em minutos/horas, em datas, no fuso ou no resumo de cumprimento
fontes:
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/util/Jornada.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/service/RegistroTrabalhoService.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/dto/ResumoCumprimentoResponse.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/config/RelogioConfig.java
  - cpma-desktop-delegado/src-web/utils/formatters.ts
  - cpma-desktop-delegado/src-web/utils/datas.ts
  - contracts/horas-turnos.json
---

# Jornada e datas

O servidor e a unica fonte dos minutos cumpridos. Os horarios entram como texto `HH:mm`, viram `LocalTime`, e o total sai de `Jornada.minutos`. A tela so mostra uma previa da mesma conta. Vocabulario geral: [glossario](../glossario.md).

## Regras

- Quatro tipos, cada um com um lugar:
  - dia de calendario: `LocalDate` / coluna `DATE` (`dataTrabalho`, `dataInicio`, `dataTermino`, `dataNascimento`), JSON `yyyy-MM-dd`;
  - horario do dia: `LocalTime` / `TIME(6)` (`horarioInicio`, `horarioAlmoco`, `horarioVolta`, `horarioSaida`), sem fuso, JSON `HH:mm`;
  - instante: `Instant` / `TIMESTAMP WITH TIME ZONE` (`criadoEm`, `dataGeracao`, `dataExpiracao`, `dataUso`, `dataHora` do log), JSON em UTC com `Z`;
  - duracao: `minutosCumpridos`, `int` em minutos. Nao existe mais coluna de horas decimais em `RegistroDeTrabalho`.
- Minutos por turno (`Jornada.minutos`): soma exata de entrada->almoco e volta->saida. Um turno so conta com inicio e fim, fim depois do inicio. Sem nenhum turno completo, vale entrada->saida. Sem arredondar. Exemplos: 08:00/12:20/13:00/17:00 = 500; 08:00/12:00/sem volta/17:00 = 240; 08:00/sem almoco/sem volta/17:00 = 540.
- A regra tem fonte unica em `contracts/horas-turnos.json`. Backend e painel (`calcularMinutosTrabalhados`) leem o mesmo arquivo nos testes. Mudou a regra: mude o JSON e os dois lados no mesmo commit.
- A requisicao de registro (`CadastroRegistroTrabalhoRequest`) nao tem campo de horas: o cliente nao envia minutos nem horas.
- Horas decimais (`horasCumpridas`, `horasRestantes`) existem so para leitura. O valor exato e `minutosCumpridos` / `minutosRestantes`. Nunca some horas decimais; some minutos.
- "Hoje" vem do bean `Clock` (`RelogioConfig`), fuso da propriedade `cpma.fuso-horario`, e nao do fuso da maquina. Em servico novo, injete `Clock`; nao chame `LocalDate.now()` sem relogio.
- Instante de evento (codigo de acesso, expiracao) usa `Instant.now()` e e comparado como instante: nao depende de fuso.

## Fluxo

`POST /registros-trabalho` -> `RegistroTrabalhoService.registrar`:

1. Trava o apenado (`UsuarioRepository.findByPenaWithLock`) antes de ler a pena: lancamentos e edicao da pena dele acontecem um por vez. Nao leia a pena antes da trava. Pena inexistente: `PENA_NOT_FOUND` (404). Instituicao ausente vale a principal; informada, tem de ser a principal ou uma vinculada: `INSTITUICAO_FORA_DA_PENA` (422) ou `INSTITUICAO_NOT_FOUND` (404).
2. `@Pattern` de `FormatoHorario` no DTO: horario fora de `HH:mm` (00:00 a 23:59) -> `VALIDATION_FAILED` (422). Vazio equivale a nao informado. Data impossivel (2026-02-30) -> `MALFORMED_REQUEST` (400).
3. `validarData`: depois de hoje -> `DATA_FUTURA` (422); antes de `Pena.dataInicio` -> `DATA_ANTERIOR_A_PENA` (422). O dia de hoje e o primeiro dia da pena valem.
4. `validarJornada`: fora de ordem -> `HORARIOS_FORA_DE_ORDEM` (422); almoco sem volta com saida, ou volta sem almoco com entrada -> `ALMOCO_INCOMPLETO` (422, `Jornada.almocoIncompleto`; so a manha ou so a tarde continuam validos; o contrato `horas-turnos.json` segue descrevendo so a conta dos minutos); zero minutos -> `JORNADA_SEM_HORAS` (422); coincide com outro registro do apenado no mesmo dia, em qualquer pena dele -> `JORNADA_SOBREPOSTA` (409).
5. `recusarSePenaCumprida`: se os minutos ja lancados alcancam o total (`CalculadoraExecucaoPenal.penaCumprida`, a mesma regra do `status` do resumo) -> `PENA_CONCLUIDA` (409, B55). A jornada que completa a pena entra inteira, mesmo passando do total. Excluir um registro ou aumentar o total da pena reabre o lancamento. Fica por ultimo de proposito: reenviar a jornada que completou responde `JORNADA_SOBREPOSTA`.
6. Grava `minutosCumpridos = jornada.minutos()`.
7. `avisoDoDia`: se o dia do apenado, somando todas as penas, passou de 8 h (`CalculadoraExecucaoPenal.excedeLimiteDiarioLep`), a resposta traz `aviso`. Nao recusa; 8 h exatas nao avisam. So a resposta do lancamento (`RegistroLancadoResponse`) tem esse campo: as listas, que o totem tambem le, nao.

Ordem (`Jornada.emOrdem`): os horarios informados seguem entrada, almoco, volta, saida, estritamente crescentes. So almoco e volta podem ser iguais, e nesse caso contam como um horario so. Nao ha turno noturno (22:00 a 02:00 e recusado). Sem volta, a tarde nao conta (so o primeiro turno soma).

Sobreposicao (`Jornada.sobrepoe`): compara turnos; encostar (fim de um = inicio do outro) e permitido.

Correcao (`DELETE /registros-trabalho/{id}` -> `RegistroTrabalhoService.excluir`): nao ha edicao; apaga-se o registro errado e lanca-se de novo. Na mesma transacao grava um `EventoAdministrativo` com quem apagou e o que havia nele. O registro e travado (`findByIdWithLock`): de duas exclusoes simultaneas, a segunda recebe `REGISTRO_NOT_FOUND` (404).

Resumo (`GET /penas/{id}/resumo`, usado pelo painel e pelo totem; a copia em `/registros-trabalho/pena/{id}/resumo` saiu no B97):
- `minutosCumpridos` = soma no banco; `minutosRestantes` = `horasTotais * 60` menos isso, minimo 0;
- `status` = `CONCLUIDA` quando `minutosRestantes == 0`, senao `EM_CUMPRIMENTO`. Decide pelos minutos, nao pelas horas decimais;
- `percentualConcluido` calculado sobre minutos, 2 casas arredondadas para baixo: so da 100 quando nao falta nenhum minuto (B56). As telas mostram 1 casa, tambem para baixo, com `formatarPercentual` (`cpma-desktop-delegado/src-web/utils/formatters.ts`, `cpma-desktop-totem/src-web/utils/prontuario.ts`).

Onde cada tela mostra:
- Folha de ponto: `cpma-desktop-delegado/src-web/components/CadastroRegistroDeTrabalhoView.tsx` mostra previa em `formatarMinutos` (ex.: 500 -> `8h20`) e envia so os horarios. A previa nao e gravada. Marca "Mais de 8h no dia" somando so as linhas da grade. Depois de salvar, se o servidor mandar `aviso`, a tela mostra um por dia e fica aberta; sem aviso, volta ao inicio.
- Detalhe do apenado: `DetalheApenadoView.tsx` tem o botao que exclui um registro e mostra progresso, cumpridas e restantes a partir do resumo do servidor, na pena escolhida (ver [penas](penas.md)).
- Totem: `cpma-desktop-totem/src-web/utils/prontuario.ts` (`horasDaPena`, `formatarMinutos`, `fimDoDia`) usa o resumo do servidor; sem resumo mostra so o total da pena como restante.

## Armadilhas

- No painel, `dataLocalIso` (`cpma-desktop-delegado/src-web/utils/datas.ts`) monta o dia no fuso da maquina. `toISOString()` devolve UTC e troca o dia depois das 21h em Sao Paulo. `formatarData` converte para dia local so quando o texto termina em `Z`.
- `diasDaGradeMensal` gera so segundas e quartas do mes ate hoje e nao antes do inicio da pena, para o servidor nao recusar.
- A folha envia uma linha por requisicao e tira da grade cada linha gravada. Se uma falha, as anteriores ja estao salvas; reenviar a grade nao duplica o que saiu dela.
- A previa do painel aceita horario fora de ordem (conta 0 no turno) mas o servidor recusa. A previa nao substitui a validacao.
- Migracao `V2__datas_e_jornada_com_tipos_nativos.sql` converteu texto para tipos nativos e horas para minutos. Casos duvidosos foram para a tabela `migracao_datas_revisao`. Ver [banco-e-migracoes](banco-e-migracoes.md).
- `CalculadoraExecucaoPenal.atendeMinimoSemanalLep` existe e e testado, mas nada o chama: o minimo de 7 h por semana nao e conferido.

## Como provar

- Backend (banco descartavel, ver [testes](testes.md)):
  `docker run -d --rm --name cpma-test -p 127.0.0.1:55432:5432 -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=cpma postgres:16-alpine`
  `cd cpma-backend && CPMA_TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/cpma mvn -o -q test`
  Subir o backend aplica as migracoes do Flyway no banco de `CPMA_DB_URL` (padrao: banco local, porta 5432). Os testes usam so `CPMA_TEST_DB_URL`.
- Minutos e contrato: `cpma-backend/src/test/java/br/gov/sp/cpma/JornadaTest.java`; painel: `cpma-desktop-delegado/src-web/utils/formatters.test.ts`.
- Envios simultaneos, duas penas, aviso de 8 h, instituicao e edicao da pena, com banco: `cpma-backend/src/test/java/br/gov/sp/cpma/RegrasDasHorasTest.java`.
- Validacoes, sobreposicao, resumo exato: `cpma-backend/src/test/java/br/gov/sp/cpma/RegistroTrabalhoServiceTest.java`.
- Conversao de horas e percentual: `cpma-backend/src/test/java/br/gov/sp/cpma/CalculadoraExecucaoPenalTest.java`.
- Migracao V2: `cpma-backend/src/test/java/br/gov/sp/cpma/MigracaoDatasTest.java`.
- Datas do painel (fuso Sao Paulo fixado em `vitest.config.ts`): `cpma-desktop-delegado/src-web/utils/datas.test.ts`. Rode `npx vitest run` em `cpma-desktop-delegado`.
- Fuso configurado e instantes em JSON: sem teste direto de `RelogioConfig`; o relogio fixo aparece em `RegistroTrabalhoServiceTest`.
