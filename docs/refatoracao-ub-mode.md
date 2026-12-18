# Log da refatoração (ub-mode)

Registro de cada ação da refatoração e do motivo dela, conforme a prática "Keep a Log" da skill `ub-mode`. O plano completo está descrito no PR do branch `refactor/ub-mode`.

## Como medir

| Medida | Comando (na raiz do repositório) |
|---|---|
| Testes do backend | `mvn -f cpma-backend/pom.xml test` (com `CPMA_DB_URL` apontando para um PostgreSQL de teste) |
| CRAP (complexidade × cobertura) | `crapper --use-existing-coverage -s cpma-backend` depois do `mvn test` |
| Duplicação | `dryer -s <módulo>` |
| Mutação | `mutator --use-existing-coverage --test-command "<testes do pacote>" <pasta>` |

Os testes lentos ou de integração têm `@Tag("no-mutate")`. O `pom.xml` mapeia `-DexcludeTags=no-mutate` (usado pelo mutator) para o `excludedGroups` do Surefire.

Para não conflitar com um PostgreSQL local na porta 5432, os testes podem usar um container descartável:

```bash
docker run -d --name cpma-postgres-test -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=cpma -p 127.0.0.1:55432:5432 postgres:16-alpine
export CPMA_DB_URL=jdbc:postgresql://127.0.0.1:55432/cpma
```

## Linha de base (antes da refatoração)

| Módulo | Medida | Valor |
|---|---|---|
| cpma-backend | Testes | 112 passando (107 sem `no-mutate`) |
| cpma-backend | Funções medidas pelo crapper | 686 |
| cpma-backend | Funções com CRAP ≥ 10 | 24 |
| cpma-backend | Funções sem cobertura | 218 (os testes de controller usam services mockados) |
| cpma-backend | Pares duplicados (dryer ≥ 0,8) | 37 |
| cpma-facial-service | Pares duplicados (dryer ≥ 0,8) | 0 |
| cpma-desktop-delegado | Testes | 0 |
| cpma-desktop-totem | Testes | 0 |

Piores CRAP do backend na linha de base: `PenaService.atualizar` (182), `AdminAuthFilter.doFilterInternal` (110), `RegistroTrabalhoService.calcularHorasPelosHorarios` (110), `AdminAuthFilter.isAcessoPermitidoApenado` (72), `UsuarioService.atualizar` (72).

## Ações

| # | Ação | Motivo | Prova |
|---|---|---|---|
| 0.1 | Criado o branch `refactor/ub-mode` a partir de `feat/apiServerBackend` | Refatoração em PR separado do PR #6 | — |
| 0.2 | `.metrics/` no `.gitignore` | Métricas são geradas, não versionadas | `git status` limpo após rodar as ferramentas |
| 0.3 | `@Tag("no-mutate")` em `PostgresIntegrationTest`, `E2EWorkflowIntegrationTest` e `TotemConcurrencyTest`; `excludeTags` mapeado no `pom.xml` | Cada mutante roda os testes; os lentos não devem entrar nesse ciclo | `mvn test`: 112 testes; com `-DexcludeTags=no-mutate`: 107 |
| 0.4 | Criado `docs/glossario.md` | "Model the Domain": manter um glossário do domínio | — |
