# CPMA - Penas Alternativas

O CPMA gerencia penas alternativas: o delegado cadastra apenados, instituicoes, penas e frequencia em um painel desktop. O apenado consulta o proprio prontuario em um totem, depois de digitar um codigo de 6 digitos e passar por reconhecimento facial. Tudo roda em um PC so, sem porta aberta na rede, com um backend REST, um servico biometrico e o PostgreSQL. Termos do dominio: `docs/glossario.md` (se divergir de `docs/ia/`, vale `docs/ia/`, conferido no codigo).

## Modulos

| Pasta | Tecnologia | Porta |
|---|---|---|
| `cpma-backend/` | Java 17, Spring Boot 3.3, JPA, Flyway, PostgreSQL | 8080, contexto `/api/v1` |
| `cpma-desktop-delegado/` | Electron, React 18, TypeScript, Tailwind, Vite | 3000 (dev) |
| `cpma-desktop-totem/` | Electron, React, TypeScript, sidecar facial local | 3001 (dev) |
| `cpma-facial-service/` | Python, FastAPI, OpenCV, YuNet, FaceNet ONNX | 8001, so `127.0.0.1` |
| `contracts/` | JSON lidos por testes de mais de um modulo | - |

O banco oficial sobe pelo `docker-compose.yml` (container `cpma-postgres`, porta 5432 em `127.0.0.1`). O backend chama o servico facial em `/compare`; o totem so conversa com o backend e com o sidecar local da propria maquina.

## Nunca faca

- Nao suba o backend apontando para a porta 5432 para experimentar. O padrao de `CPMA_DB_URL` e esse banco, que pode ser o real, e subir aplica as migracoes do Flyway nele. Os testes usam so `CPMA_TEST_DB_URL`, um Postgres descartavel em outra porta (comando em [testes](docs/ia/testes.md)), e recusam a 5432.
- Nao abra `db.properties`, `.env` nem arquivos de credenciais, e nao copie senhas, chaves ou tokens do `application.properties` para codigo, teste ou documento. Cite so o nome da propriedade.
- Nao edite uma migracao ja aplicada (`V1` a `V9` em `cpma-backend/src/main/resources/db/migration/`). Mudanca de esquema e uma `V10__*.sql` nova ([banco-e-migracoes](docs/ia/banco-e-migracoes.md)).
- Nao mude `contracts/*.json` sem rodar todos os testes que o leem (tabela em [testes](docs/ia/testes.md)).

## Comandos verificados

| Onde | Comando |
|---|---|
| `cpma-backend` | `CPMA_TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/cpma mvn -o -q test`, depois de subir o Postgres descartavel de [testes](docs/ia/testes.md) |
| `cpma-desktop-delegado`, `cpma-desktop-totem` | `npx tsc --noEmit`, `npx vitest run`, `npx vite build` |
| `cpma-facial-service` | `.venv/bin/python -m pytest -q` |
| Documentacao para LLM | `node scripts/verificar-docs-ia.mjs` |

Os scripts da raiz (`start_admin.bat`, `start_totem.bat`, `run_backend.bat`, `test_all.bat`) sao para Windows; `test_all.bat` para se faltar `CPMA_TEST_DB_URL`. Os dois `start_*` recompilam a tela a cada abertura (`scripts/preparar_tela.ps1`, que chama `npm run build`); o `build` dos dois apps e `tsc --noEmit && vite build`, entao erro de tipo para a abertura e o `test_all.bat` (B95). `start_admin` so anuncia "PRONTO" quando `/totem/status` responde `cpma-backend`; para com a mensagem se o banco, o servidor ou a porta falharem, e nunca encerra programa alheio nas portas 8080 e 8001 (B49, B50). Nao ha PowerShell no Linux: esses scripts nao foram executados aqui.

## Se for mexer em X, leia Y

| Tarefa | Documento |
|---|---|
| Rota, DTO, formato e codigo de erro, cadastro e edicao de apenado ou instituicao, PUT com nulo ou vazio | [api](docs/ia/api.md) |
| Proteger rota nova, login, token, filtro, IP, chave do terminal, CORS, log de acesso | [seguranca](docs/ia/seguranca.md) |
| Tabela, entidade, migracao, tipos, banco antigo | [banco-e-migracoes](docs/ia/banco-e-migracoes.md) |
| Rodar ou escrever testes, contratos | [testes](docs/ia/testes.md) |
| Data, horario, fuso, minutos, registro de trabalho | [jornada-e-datas](docs/ia/jornada-e-datas.md) |
| Cadastro, edicao, termino, codigo e idempotencia da pena | [penas](docs/ia/penas.md) |
| Fluxo do totem, codigo de acesso, sessao do apenado | [totem-e-acesso](docs/ia/totem-e-acesso.md) |
| Reconhecimento facial, limiar, vivacidade, camera | [biometria](docs/ia/biometria.md) |
| Telas do painel do delegado | [delegado](docs/ia/delegado.md) |
| Decisoes ja tomadas e o que ficou fora do escopo | [decisoes](docs/ia/decisoes.md) |

Cada modulo tem regras curtas em `.claude/rules/` (`backend.md`, `delegado.md`, `totem.md`, `facial.md`), carregadas ao editar seus arquivos.

## Agentes e skill do projeto

Ficam em `.claude/agents/`; use pelo nome.

| Agente | Para que |
|---|---|
| `orquestrador` | Coordena trabalho grande, cruza o que os outros trazem e decide com base em prova. Nao edita codigo |
| `cacador-de-bugs` | Le um lote de arquivos inteiro e devolve bugs com cenario concreto. Somente leitura |
| `verificador` | Tenta derrubar um achado, reproduzindo-o com teste ou comando em uma worktree propria |
| `documentador` | Escreve e atualiza `CLAUDE.md`, `.claude/rules/` e `docs/ia/` |

A skill `/varredura [modulo ou caminho]` (`.claude/skills/varredura/SKILL.md`) roda o orquestrador: inventario, lotes por modulo, verificacao de cada achado e relatorio por gravidade. Ela nao corrige nada; quem escolhe o que corrigir e a pessoa.

## Convencoes do codigo

- Dominio, classes, campos, mensagens e commits em portugues (`Pena`, `Usuario`, `RegistroDeTrabalho`). Commits no estilo `feat(penas): ...`, `docs: ...`. "Apenado" e o termo de negocio; no codigo e `Usuario`.
- Nao ha Spring Security. A protecao esta em filtros de servlet ([seguranca](docs/ia/seguranca.md)).
- Erro de regra de negocio e `DomainException(codigo, mensagem, status)`, e o `GlobalExceptionHandler` o transforma em `StandardApiError` (`status`, `code`, `message`, `timestamp`, `errors`). Os filtros usam outro formato (`error`, `code`, `mensagem`). Os dois fronts leem `message`, `mensagem` e `error`.
- Mensagens dos services vao sem acento; textos de tela, com acento. O codigo de erro nao se traduz e as telas podem depender dele.
- Data, horario e minutos usam tipos nativos; minutos e a estimativa do termino sao calculados no servidor (o termino informado pelo delegado prevalece). Detalhes em [jornada-e-datas](docs/ia/jornada-e-datas.md).
- Teste de comportamento novo acompanha a mudanca. Todo `@SpringBootTest` ou de migracao precisa de Postgres e e pulado sem ele; "verde" com testes pulados nao prova banco. Confira `skipped` em `cpma-backend/target/surefire-reports/`.

## Antes de concluir

1. Rode a suite do modulo mexido (tabela de comandos) e as que leem o mesmo contrato.
2. Se mudou rota, regra, tabela ou fluxo, atualize o documento de `docs/ia/` correspondente (ou chame `documentador`).
3. Rode `node scripts/verificar-docs-ia.mjs` quando tocar em `CLAUDE.md`, `.claude/rules/` ou `docs/ia/`.
