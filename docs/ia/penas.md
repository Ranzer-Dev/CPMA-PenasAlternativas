---
assunto: cadastro, edicao e exclusao de pena, chave de idempotencia, termino estimado e codigos
leia-quando: vai mexer em PenaService, no formulario de pena, no calculo de termino, no codigo da pena ou do apenado, ou em qual pena uma tela mostra
fontes:
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/service/PenaService.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/controller/PenaController.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/dto/CadastroPenaRequest.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/util/CalculadoraExecucaoPenal.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/util/CodigoPenaCalculator.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/repository/UsuarioRepository.java
  - cpma-backend/src/main/resources/db/migration/V3__pena_chave_idempotencia.sql
  - cpma-desktop-delegado/src-web/components/CadastroPenaView.tsx
  - cpma-desktop-delegado/src-web/cadastros/formularios.ts
---

# Penas

A pena liga um apenado a uma instituicao principal, com carga total e semanal. O cadastro e idempotente por chave e trava o apenado; o termino e decidido no servidor. Termos gerais: [glossario](../glossario.md). Minutos e registros: [jornada-e-datas](jornada-e-datas.md).

## Regras

- Cadastro (`POST /penas`, `PenaService.cadastrar`) exige `usuarioId`, `instituicaoId`, `tipoPena`, `dataInicio`, `horasSemanais` e `horasTotais` (minimo 1 cada). Resposta sempre `201`, inclusive no reenvio.
- Edicao (`PUT /penas/{id}`, `PenaService.atualizar`) nao tem `@Valid`, porque campo ausente mantem o valor.
- Limites, no cadastro e na edicao (`recalcularPrazo`): 1 a 5000 horas totais e 1 a 44 semanais (`HORAS_INVALIDAS`, 422); termino nao anterior ao inicio (`TERMINO_ANTES_DO_INICIO`, 422).
- A edicao respeita as jornadas (`recusarContraJornadas`): nao reduz o total abaixo do cumprido (`HORAS_ABAIXO_DO_CUMPRIDO`, 409) nem adia o inicio para depois do primeiro dia trabalhado (`INICIO_DEPOIS_DE_JORNADA`, 409). So barra a mudanca: pena que ja estava assim no banco continua editavel nos outros campos. Trava o apenado, como o lancamento de jornada.
- Chave de idempotencia: `chaveIdempotencia` (UUID, opcional) em `CadastroPenaRequest`, coluna `pena.chave_idempotencia` com restricao UNIQUE (`V3__pena_chave_idempotencia.sql`). So vale no cadastro; a edicao nao a altera.
- Trava: `UsuarioRepository.findByIdWithLock` (`PESSIMISTIC_WRITE`) e a primeira coisa do cadastro. Dois envios do mesmo apenado correm um por vez; a busca pela chave acontece depois da trava. Nao mova a busca para antes.
- Reenvio com a mesma chave: devolve a pena ja criada, sem nova pena e sem avancar o codigo do apenado. Se qualquer dado diferir, `PENA_JA_CADASTRADA` (409). `dataTermino` e `outrasInstituicoesIds` ausentes no reenvio nao contam na comparacao (`mesmosDados`).
- Termino (`PenaService.recalcularPrazo`):
  - informado em `dataTermino`: vale como veio;
  - nao informado e com `dataInicio`: `dataInicio` + `ceil(horasTotais * 7 / horasSemanais)` dias, em aritmetica inteira (`CalculadoraExecucaoPenal.calcularDataTerminoEstimada`; a conta em double dava 1 dia a mais em divisoes exatas, B53);
  - sem inicio: fica vazio.
  `tempoPena` (meses) = `horasTotais / (horasSemanais * 4)`, recalculado a cada gravacao.
- Edicao com campo nulo mantem o valor (`mesclarDados`): `tipoPena` nulo ou em branco, datas, horas, textos, `instituicaoId`. Para limpar `descricao`, `atividadesAcordadas` ou `diasSemanaEHorariosDisponivel`, o pedido manda `""`. `outrasInstituicoesIds` nulo mantem os vinculos; lista informada, mesmo vazia, substitui. Mas o termino e recalculado em toda edicao: sem `dataTermino` no pedido, o termino volta a ser o estimado (o informado antes se perde).
- Codigo da pena: `CodigoPenaCalculator.calcularProximoCodigo(quantidade)` com a quantidade de penas do apenado antes de gravar: `1a`, `1b`, ... `1z`, `2a`. Exemplos no glossario.
- Codigo do apenado e a mesma coluna: `Usuario.codigo`. O apenado nasce com o codigo informado no cadastro (o painel sugere `PENA-001`, `proximoCodigoApenado`); cada pena cadastrada o sobrescreve com o codigo dela. `PenaResponse.codigoAtualUsuario` le essa coluna. Excluir pena nao recalcula o codigo.
- Exclusao (`DELETE /penas/{id}`): so de pena sem jornada; com registro de trabalho, `PENA_COM_JORNADA` (409). Grava `PENA_EXCLUIDA` em `evento_administrativo` e limpa as instituicoes vinculadas; `PENA_NOT_FOUND` (404) se nao existe. Excluir o apenado (`UsuarioService.excluir`) segue a mesma regra (`APENADO_COM_JORNADA`), leva junto penas e codigos de acesso e mantem os registros de acesso, sem o vinculo (`desvincularDoUsuario`).

## Fluxo

Painel (`CadastroPenaView`):
1. A tela gera `chave` com `novaChaveIdempotencia` ao abrir e so a troca quando o formulario e limpo (apos sucesso ou "Nova Pena"). Falha de rede mantem a chave, entao reenviar nao cria outra pena.
2. A cada mudanca de horas ou inicio, chama `POST /penas/estimativa` (`calcularEstimativa`, sem gravar) dentro de `comNovasTentativas`. Calculo puro, seguro repetir. A data de termino vem so dessa resposta; se falhar, o campo fica vazio e segue como `null`, e o servidor calcula ao salvar. Resposta atrasada nao troca data que o delegado digitou.
3. `estimativaLocal` calcula so semanas e meses para exibir; nunca a data.
4. Salvar: `POST /penas` com a chave, ou `PUT /penas/{id}` ao editar. O POST nao e repetido sozinho.
5. Em `PENA_JA_CADASTRADA` a tela recarrega a lista e mostra a mensagem.

Qual pena cada tela mostra: `GET /penas/usuario/{id}` vem por `dataInicio` decrescente e, no empate, pela cadastrada por ultimo. Com mais de uma pena, nenhuma tela decide sozinha sem deixar as outras a vista:
- Ficha (`DetalheApenadoView.tsx`): abre na mais recente e mostra um seletor. Resumo e registros sao os da pena escolhida; enquanto carregam ou se falharem aparece "—", nunca zero.
- Totem (`EtapaProntuario.tsx`): um botao por pena. `carregarProntuarioApenado` ja traz resumo e registros de todas (`PenaDoProntuario`).
- Folha de ponto (`CadastroRegistroDeTrabalhoView.tsx`): a pena unica vem escolhida; com mais de uma, o delegado escolhe, ou vale a que estava aberta na ficha. A instituicao acompanha a pena, e a lista so traz as da pena (principal e vinculadas). O painel nao tem campo para vincular outras: para lancar em outro lugar, muda-se a instituicao da pena.

## Armadilhas

- Textos opcionais vazios: no cadastro saem do pedido como `undefined` (`textoOuNada`); na edicao vao como `""` (`payloadDaPena(f, { edicao: true })`), para o servidor apagar. Nao mude o cadastro: o reenvio com a mesma chave compara os campos assim.
- Na tela de edicao, o apenado nao muda (seletor desabilitado; o servidor ignora `usuarioId` no `PUT`). Mudar horas totais, horas semanais ou inicio limpa o termino, que volta preenchido com a nova estimativa; o termino digitado depois disso e o que vale. Abrir a edicao mantem o termino gravado. Teste: `cpma-desktop-delegado/src-web/components/CadastroPenaView.edicao.test.tsx`.
- Reenvio com a mesma chave e dado alterado e recusado de proposito, para nao parecer que a edicao foi salva. Para alterar, use `PUT`.
- Envios simultaneos com a mesma chave so dao uma pena por causa da ordem trava, busca, grava; o teste de concorrencia cobre isso.
- O apenado fica com o codigo da ultima pena cadastrada; ele muda a cada pena, e dois apenados podem ter o mesmo, entao nao serve como identificador (use `idUsuario`).
- `GET /penas/{id}/resumo` aceita a sessao do apenado so se a pena e dele. Ver [seguranca](seguranca.md).
- Subir o backend aplica as migracoes do Flyway no banco de `CPMA_DB_URL` (padrao: banco local, porta 5432). Os testes usam so `CPMA_TEST_DB_URL`.

## Como provar

- Regras de cadastro, edicao, exclusao e reenvio: `cpma-backend/src/test/java/br/gov/sp/cpma/PenaServiceTest.java` (unitario, sem banco).
- Concorrencia e chave no Postgres real: `cpma-backend/src/test/java/br/gov/sp/cpma/PenaIdempotenciaTest.java`. Exige banco; use a porta 55432:
  `docker run -d --rm --name cpma-test -p 127.0.0.1:55432:5432 -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=cpma postgres:16-alpine`
  `cd cpma-backend && CPMA_TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/cpma mvn -o -q test`
- Rotas e JSON: `cpma-backend/src/test/java/br/gov/sp/cpma/PenaControllerTest.java`.
- Termino, meses, dias: `cpma-backend/src/test/java/br/gov/sp/cpma/CalculadoraExecucaoPenalTest.java`; codigos: `cpma-backend/src/test/java/br/gov/sp/cpma/CodigoPenaCalculatorTest.java`.
- Tela (chave reenviada, termino do servidor, estimativa atrasada): `cpma-desktop-delegado/src-web/components/CadastroPenaView.test.tsx`; montagem do pedido: `cpma-desktop-delegado/src-web/cadastros/formularios.test.ts`. Rode `npx vitest run` em `cpma-desktop-delegado`.
- Mais de uma pena: `DetalheApenadoView.test.tsx` e `CadastroRegistroDeTrabalhoView.test.tsx` (painel), `TotemKioskView.test.tsx` e `cpma-desktop-totem/src-web/services/totemApi.test.ts` (totem).
