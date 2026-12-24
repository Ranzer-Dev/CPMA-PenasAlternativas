---
assunto: como rodar cada suite, o que os testes importantes provam, testes pulados e contratos compartilhados
leia-quando: for rodar, escrever ou interpretar testes de qualquer modulo
fontes:
  - cpma-backend/pom.xml
  - cpma-backend/src/test/java/br/gov/sp/cpma/PostgresIntegrationTest.java
  - cpma-backend/src/test/java/br/gov/sp/cpma/ProntuarioContratoTest.java
  - cpma-desktop-delegado/vitest.config.ts
  - cpma-desktop-totem/vitest.config.ts
  - cpma-facial-service/pytest.ini
  - cpma-facial-service/tests/test_api.py
  - contracts/facial-compare.json
  - test_all.bat
---

# Testes

Quatro suites independentes: backend (JUnit), painel do delegado e totem (Vitest) e servico facial (pytest). Os contratos em `contracts/` ligam as pontas: o mesmo JSON e lido por testes de mais de um modulo. A suite do backend toca o PostgreSQL; leia o aviso antes de roda-la.

## Regras

- **Backend so contra Postgres descartavel.** Os testes usam so o banco de `CPMA_TEST_DB_URL` e nunca o de `CPMA_DB_URL`, que e o do sistema. `BancoDeTeste` recusa a porta 5432, escrita ou implicita. `test_all.bat` para com erro se a variavel faltar.
- Cada suite se prova sozinha, sem as outras no ar. Nenhuma sobe o servico facial: os testes do backend usam `@MockBean` ou um servidor local.
- Teste novo prova a regra, nao a implementacao. Escreva o cenario que quebra se a regra for removida.
- Mudou um JSON de `contracts/`? Rode todos os testes que o leem (tabela abaixo) antes de concluir.
- Teste que passa pelo filtro do totem leva `@TotemDeTeste` (`cpma-backend/src/test/java/br/gov/sp/cpma/TotemDeTeste.java`): fixa chave do terminal, IPs e filtro, para o resultado nao depender de `CPMA_TOTEM_TERMINAL_KEY` ou `CPMA_TOTEM_ALLOWED_IPS` no ambiente de quem roda (B98). A chave dos testes e `TotemDeTeste.CHAVE`, nao a do `application.properties`. Teste WebMvc que carrega o `TotemController` precisa de `@MockBean SaudeDoBanco`.
- Teste lento ou de integracao leva `@Tag("no-mutate")`; o `pom.xml` mapeia `-DexcludeTags=no-mutate` para o `excludedGroups` do Surefire.

## Como rodar

| Modulo | Comando | Banco |
|---|---|---|
| `cpma-backend` | `docker run -d --rm --name cpma-test -p 127.0.0.1:55432:5432 -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=cpma postgres:16-alpine` e depois `cd cpma-backend && CPMA_TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/cpma mvn -o -q test` | sim |
| Um teste do backend | o mesmo com `-Dtest=NomeDaClasse` | apenas se a classe for de integracao (ver "Testes pulados") |
| `cpma-desktop-delegado` | `npx tsc --noEmit`, `npx vitest run`, `npx vite build` | nao |
| `cpma-desktop-totem` | os mesmos tres comandos | nao |
| `cpma-facial-service` | `.venv/bin/python -m pytest -q` | nao |
| `scripts/launcher.js` (o `npm run start:admin`, `start:totem`, `test:all` da raiz) | `node --test scripts/launcher.test.cjs` (no Windows os casos com `.bat` falso sao pulados) | nao |

Ao terminar, `docker stop cpma-test` remove o banco descartavel e os dados dele.

Vitest fixa `TZ=America/Sao_Paulo` em `vitest.config.ts` e resolve `@contracts` para a pasta `contracts/`. O pytest usa `pythonpath = .` de `pytest.ini`, entao rode a partir de `cpma-facial-service`.

## Testes pulados sem banco

`@TesteComBanco` marca a classe que precisa de banco. Sem `CPMA_TEST_DB_URL` ela e pulada; com a variavel errada ou o banco fora do ar, ela falha. Usuario e senha: `CPMA_TEST_DB_USER` e `CPMA_TEST_DB_PASS` (padrao do Postgres descartavel). Hoje sao: `PostgresIntegrationTest`, `E2EWorkflowIntegrationTest`, `TotemConcurrencyTest`, `PenaIdempotenciaTest`, `ExclusaoDeRegistroTest`, `AcessoDoPainelTest` e `MigracaoDatasTest`. Suite verde com esses pulados nao prova nada sobre banco, migracao ou concorrencia: confira a contagem de pulados na saida do Maven. Os demais testes (`@WebMvcTest`, unitarios) nao usam banco.

## O que os testes importantes provam

| Teste | Prova |
|---|---|
| `SessaoApenadoSecurityTest`, `PoliticaAcessoApenadoTest` | apenado so le o proprio dado, com GET, rota inteira casada, com e sem `/api/v1` |
| `TotemSecurityFilterTest`, `IpWhitelistTest` | IP, CIDR, chave do terminal e preflight |
| `ReconhecimentoFacialSecurityTest` | `/totem/reconhecer` recusa sem token (401) e com token de apenado (403) |
| `TotemServiceTest`, `TotemConcurrencyTest` | etapas 1 e 2; codigo de uso unico sob concorrencia |
| `CodigoEReconhecimentoTest`, `MigracaoCodigoAcessoTest` | identificacao 1:N devolve o mais parecido; etapa 2 sem banco preso durante o servico facial; um codigo `ATIVO` por apenado e por numero; a `V7` |
| `RegistroTrabalhoServiceTest`, `JornadaTest` | minutos exatos, dia futuro ou anterior a pena, sobreposicao |
| `RegrasDasHorasTest` | a mesma hora nao conta duas vezes (envio simultaneo, duas penas); mais de 8 h no dia grava e avisa; instituicao da pena; edicao respeita o cumprido |
| `CadastroDoApenadoTest`, `MigracaoCpfTest` | o mesmo CPF com e sem pontos e uma pessoa so; codigo pode se repetir; a `V6` para se houver CPF repetido |
| `AcessoDoPainelTest` | login so da propria maquina; conta antiga precisa trocar a senha |
| `ExclusaoDeRegistroTest` | apagar registro tira as horas do total e deixa um evento; com jornada, pena e apenado nao saem; sem jornada, a auditoria de acesso fica |
| `PenaServiceTest`, `PenaIdempotenciaTest` | edicao com nulo mantendo; mesma chave cria uma pena so |
| `CalculadoraExecucaoPenalTest`, `CodigoPenaCalculatorTest` | limites da LEP, termino estimado, codigo `1a`, `1z`, `2a` |
| `MigracaoDatasTest` | `V2` converte dados antigos e manda o ilegivel para revisao |
| `FalhaNoTotemAuditadaTest` | recusa no totem fica gravada, com o codigo mascarado |
| `ErrosDaApiTest` | erro do banco e parametro invalido com o status certo, sem SQL nem CPF |
| `DtoJsonContratoTest`, `RotasRemovidasTest`, `GlobalExceptionHandlerTest` | nomes de campo, rotas removidas em 404, formato de erro |
| `CadastroPenaView.test.tsx` (painel) | reenvio com a mesma chave; termino vem do backend; estimativa atrasada nao troca a data digitada |
| `fluxoTotem.test.ts`, `TotemKioskView.test.tsx` (totem) | estados das etapas do totem |
| `test_motor.py`, `test_regras.py` (facial) | comparacao, vivacidade, limiar |
| `test_concorrencia.py` (facial) | duas deteccoes ao mesmo tempo nao derrubam o servico |
| `BancoDeTesteTest` | os testes nunca alcancam o banco do sistema |
| `scripts/launcher.test.cjs` | o launcher roda o `.bat` em pasta com espaco (caminho entre aspas) e sai com falha se o filho falhar ou morrer por sinal (B94) |
| `test_api.py` (facial) | `/compare`: limiar padrao e invalido, imagem ruim, contrato |

## Contratos compartilhados

Ficam em `contracts/`; o conteudo nao se repete aqui.

| Arquivo | Lido por |
|---|---|
| `contracts/cpf-casos.json` | `CpfTest`, `formatters.test.ts` do painel |
| `contracts/horas-turnos.json` | `JornadaTest`, `formatters.test.ts` do painel |
| `contracts/prontuario-apenado.json` | `ProntuarioContratoTest`, `totemApi.test.ts`, `prontuario.test.ts`, `TotemKioskView.test.tsx` |
| `contracts/facial-compare.json` | `BiometriaClientContratoTest`, `test_api.py` |

## Armadilhas

- `cpma-backend/src/test/resources/config/application.properties` prevalece sobre a configuracao do app e troca so o endereco do banco; o resto vem do app.
- Quem grava fora da transacao do teste (varias threads) apaga no `@AfterEach` o que criou.
- `@WebMvcTest` sem `@Import(SecurityConfig.class)` nao aplica o `AdminAuthFilter`; veja [seguranca.md](seguranca.md).
- Teste de data no front depende do `TZ` do `vitest.config.ts`; nao o remova.
- Cobertura de mutacao e metricas: `docs/refatoracao-ub-mode.md`.

## Como provar

- Antes de concluir uma tarefa, rode a suite do modulo mexido mais as que leem o mesmo contrato.
- Backend: confira "Tests run" e "Skipped"; pulado em integracao significa que o banco nao foi alcancado.
- Ver tambem [banco-e-migracoes.md](banco-e-migracoes.md) e [api.md](api.md).
