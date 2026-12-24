---
assunto: decisoes tomadas no projeto, com o motivo e o que foi descartado
leia-quando: for propor mudanca de arquitetura, de regra de jornada ou pena, ou estranhar uma escolha do codigo
fontes:
  - docs/refatoracao-ub-mode.md
  - docs/glossario.md
---

# Decisoes

Cada entrada diz o que vale hoje, por que, e o que nao refazer. Decisao nova entra no topo, no mesmo formato. Se uma decisao mudar, altere a entrada e diga o que a substituiu.

## Formato

```markdown
## AAAA-MM-DD: titulo curto
- **Contexto:** o problema concreto
- **Escolha:** o que vale
- **Descartado:** a alternativa e o motivo
- **Quem decidiu:** a pessoa, ou tecnico e reversivel
- **Prova:** teste ou arquivo
```

## 2026-12-21: pena cumprida nao recebe mais jornada
- **Contexto:** depois de cumprido o total, o sistema continuava aceitando jornadas sem aviso, e o painel nao dizia que a pena terminou (B55).
- **Escolha:** aceitar inteira a jornada que completa a pena, recusar as seguintes (`PENA_CONCLUIDA`) e mostrar "Concluída" na ficha.
- **Descartado:** so avisar, como nas 8 h por dia; cortar a ultima jornada no total exato.
- **Consequencia:** uma jornada esquecida, de data anterior, so entra se outra for excluida ou se o total da pena aumentar.
- **Quem decidiu:** a pessoa ("sim, pode corrigir o B55").
- **Prova:** `RegistroTrabalhoServiceTest`, `RegrasDasHorasTest.penaCumprida`, `DetalheApenadoView.test.tsx`.

## 2026-12-20: almoco sem volta e recusado
- **Contexto:** entrada 08:00, almoco 12:00 e saida 17:00, sem volta, valiam so 4 h, sem aviso, e a ficha mostrava "null" (B54).
- **Escolha:** recusar o par incompleto (`ALMOCO_INCOMPLETO`). So a manha (entrada e almoco) ou so a tarde (volta e saida) continuam valendo. A ficha mostra "sem volta" nos registros antigos.
- **Descartado:** aceitar e contar 4 h, ou adivinhar a volta.
- **Quem decidiu:** a pessoa ("recusado").
- **Prova:** `RegistroTrabalhoServiceTest.recusaHorariosIncoerentes`, `DetalheApenadoView.test.tsx`.

## 2026-12-20: codigo do totem e foto do apenado
- **Validade do codigo (B13):** fica a de hoje (60 minutos por padrao, o painel pede 1440). Sem teto novo. Quem decidiu: a pessoa ("manter").
- **Prazo de guarda da foto (B20):** em aberto, por decisao da pessoa; depende de quem responde pelos dados. Hoje a foto so sai quando o delegado clica em "Remover".

## 2026-12-20: um PC so, sem conta de fabrica
- **Contexto:** o servidor escutava na rede inteira e criava um administrador com senha e resposta secreta publicadas no codigo.
- **Escolha:** painel, servidor e totem rodam no mesmo PC, entao a API escuta so em `127.0.0.1`. O primeiro administrador e criado na tela de primeiro acesso.
- **Descartado:** CPF e senha iniciais em variavel de ambiente, porque ficariam gravados em texto no PC.
- **Quem decidiu:** a pessoa responsavel (um PC so); a forma do primeiro acesso foi escolha tecnica.
- **Prova:** `AcessoDoPainelTest`. Detalhes em [seguranca](seguranca.md).

## 2026-12-20: a mesma hora nao conta em duas penas
- **Contexto:** o mesmo horario podia ser lancado nas duas penas do apenado, ou duas vezes por envio simultaneo, e somava em dobro.
- **Escolha:** a sobreposicao e conferida em todas as penas do apenado, com ele travado.
- **Descartado:** restricao no banco (a regra e por turno, com horarios que podem faltar).
- **Quem decidiu:** a pessoa responsavel aprovou a correcao; a forma e tecnica.
- **Prova:** `cpma-backend/src/test/java/br/gov/sp/cpma/RegrasDasHorasTest.java`. Detalhes em [jornada-e-datas](jornada-e-datas.md).

## 2026-12-20: o CPF identifica o apenado, o codigo nao
- **Contexto:** o servidor recusava codigo repetido e aceitava o mesmo CPF duas vezes, com e sem pontos.
- **Escolha:** o codigo e individual de cada apenado e pode ser igual ao de outro. O CPF e gravado so com numeros e nao se repete.
- **Descartado:** a migracao juntar cadastros repetidos sozinha. Ela para e lista, porque mexe em penas e horas.
- **Quem decidiu:** a pessoa responsavel pelo projeto.
- **Prova:** `CadastroDoApenadoTest` e `MigracaoCpfTest`. Detalhes em [banco-e-migracoes](banco-e-migracoes.md).

## 2026-12-20: mais de 8 h no dia so avisa
- **Contexto:** uma jornada de 00:00 a 23:59 entrava sem nenhum sinal, e o glossario dizia que havia limite.
- **Escolha:** o servidor grava e devolve um aviso quando o dia do apenado passa de 8 h, somando todas as penas. O painel tambem marca as linhas antes de salvar.
- **Descartado:** recusar acima de 8 h.
- **Quem decidiu:** a pessoa responsavel pelo projeto.
- **Prova:** `RegrasDasHorasTest` e `CadastroRegistroDeTrabalhoView.test.tsx`. Detalhes em [jornada-e-datas](jornada-e-datas.md).

## 2026-12-20: PIN do operador no totem
- **Contexto:** um toque abria a configuracao, e dali se trocava o servidor, saia do quiosque ou fechava o programa.
- **Escolha:** PIN de 6 numeros criado na primeira abertura e conferido no processo principal do Electron, digitado na tela ou no teclado.
- **Descartado:** esconder so o botao (os handlers continuariam abertos) e `app.isPackaged` para os atalhos (o totem instalado roda por `npm run electron`, que nunca e empacotado).
- **Quem decidiu:** a pessoa responsavel (um PC, com ou sem teclado); o formato do PIN foi escolha tecnica.
- **Prova:** `cpma-desktop-totem/electron/main.test.ts`. Detalhes em [totem-e-acesso](totem-e-acesso.md).

## 2026-12-20: quem tem jornada nao se exclui
- **Contexto:** excluir um apenado ou uma pena apagava as horas cumpridas e os registros de acesso, sem rastro.
- **Escolha:** com jornada lancada, o servidor recusa (409). Sem jornada, exclui, guarda quem excluiu em `evento_administrativo` e mantem os registros de acesso, sem o vinculo.
- **Descartado por ora:** arquivar em vez de excluir. Pede tela e filtro novos.
- **Quem decidiu:** a pessoa responsavel pelo projeto.
- **Prova:** `ExclusaoDeRegistroTest`, `PenaServiceTest`, `UsuarioServiceTest`.

## 2026-12-20: registro de trabalho errado se apaga, nao se edita
- **Contexto:** nao havia como corrigir uma jornada lancada errada; a saida era excluir a pena inteira, com as horas certas.
- **Escolha:** excluir a linha e lancar de novo. Quem apagou e o que havia no registro ficam em `evento_administrativo`, sem vinculo com as outras tabelas.
- **Descartado:** editar o registro. Exigiria guardar cada versao para nao perder a prova das horas.
- **Quem decidiu:** a pessoa responsavel pelo projeto.
- **Prova:** `ExclusaoDeRegistroTest`. Detalhes em [jornada-e-datas](jornada-e-datas.md).

## 2026-12-19: documentacao por assunto, sem banco vetorial
- **Contexto:** cada sessao do Claude Code redescobria o projeto.
- **Escolha:** `CLAUDE.md` curto como indice, `.claude/rules/` por modulo e `docs/ia/` por assunto, lidos sob demanda.
- **Descartado:** busca vetorial. O conjunto e pequeno, e um indice exigiria infraestrutura e sincronizacao.
- **Quem decidiu:** a pessoa responsavel pelo projeto.
- **Prova:** `scripts/verificar-docs-ia.mjs` falha quando um documento cita arquivo ou simbolo que nao existe.

## 2026-12-19: cadastro de pena idempotente, sem calculo reserva na tela
- **Contexto:** se a resposta se perdia, salvar de novo criava outra pena. O calculo reserva do termino na tela arredondava diferente do servidor (91 contra 88 dias em 100 h a 8 h por semana).
- **Escolha:** a tela envia uma `chaveIdempotencia` por cadastro e pode repetir o pedido; a estimativa vem so do servidor.
- **Descartado:** manter o plano B na tela. Duas contas do mesmo prazo acabam divergindo.
- **Quem decidiu:** a pessoa responsavel pelo projeto.
- **Prova:** `PenaIdempotenciaTest` e `cpma-desktop-delegado/src-web/components/CadastroPenaView.test.tsx`. Detalhes em [penas](penas.md).

## 2026-12-19: datas, horarios e minutos com tipos nativos
- **Contexto:** horarios em texto e horas decimais arredondadas. Doze dias de 8h20 somavam 99,96 h e a pena de 100 h nao concluia.
- **Escolha:** `DATE` para dia, `TIME` para horario, `TIMESTAMPTZ` para evento e minutos inteiros para o total. O servidor calcula e ignora horas enviadas pela tela.
- **Descartado:** guardar inicio e fim como instante. Jornada e horario de relogio, e o fuso so atrapalharia.
- **Quem decidiu:** a pessoa responsavel pelo projeto.
- **Prova:** `JornadaTest`, `RegistroTrabalhoServiceTest` e `MigracaoDatasTest`. Detalhes em [jornada-e-datas](jornada-e-datas.md).

## 2026-12-19: nao existe jornada noturna
- **Contexto:** aceitar saida no dia seguinte complicaria ordem, sobreposicao e soma.
- **Escolha:** os horarios de um registro sao do mesmo dia e em ordem crescente.
- **Descartado:** turno que passa da meia-noite. Nao ocorre no cumprimento das penas.
- **Quem decidiu:** a pessoa responsavel pelo projeto.
- **Prova:** `RegistroTrabalhoServiceTest`.

## 2026-12-19: esquema do banco pelo Flyway
- **Contexto:** o Hibernate criava e alterava tabelas sozinho (`ddl-auto=update`) e nao converte dados existentes.
- **Escolha:** migracoes versionadas e `ddl-auto=none`. Bancos antigos entram por baseline.
- **Descartado:** script manual por ambiente, que nao deixa registro do que ja rodou.
- **Quem decidiu:** tecnico, parte da mudanca de datas.
- **Prova:** `MigracaoDatasTest`. Detalhes em [banco-e-migracoes](banco-e-migracoes.md).

## Decisoes anteriores e pontos em aberto

As escolhas da refatoracao, e o que ficou fora do escopo dela, estao em [refatoracao-ub-mode](../refatoracao-ub-mode.md). A decisao registrada la de manter horarios como texto foi substituida pela de tipos nativos, acima.
