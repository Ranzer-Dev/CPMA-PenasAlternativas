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
| 0.5 | Linha de base do mutator em `domain/util`: 64 mortos, 2 sobreviventes, 5 sem cobertura (97,0%) | Medir antes de mudar | Sobreviventes e pontos sem cobertura todos em `PasswordHasher`, que não tem teste próprio |
| 1.0 | `POST /totem/reconhecer` passa a exigir token de administrador (`AdminAuthFilter`); a checagem de token sai do `TotemService` | **Bug:** a tela de Identificação Facial do Delegado recebia 403, porque a rota só aceitava token do tipo `TOTEM`. Além disso, a busca 1:N entre todos os apenados funcionava **sem login** para quem tivesse a chave do terminal. Decisão do usuário: exigir admin | Reproduzido com teste (admin recebia `INVALID_TOKEN_TYPE`). `ReconhecimentoFacialSecurityTest`: sem token 401, admin 200, sessão do apenado 403. Suíte: 114 testes passam |
| 1.1 | Removidas 5 rotas sem nenhum cliente: `POST /totem/validar-codigo`, `POST /totem/token`, `POST /registros-trabalho/lote`, `GET /registros-trabalho/pena/{id}/ultimo`, `GET /usuarios/cpf/{cpf}`, com os métodos de service e repositório, 3 DTOs e `TokenService.gerarTokenTotem`/`validarTokenTotem` | "Subtract Before You Add". `/totem/validar-codigo` emitia o token de sessão do apenado **sem a biometria**, pulando o 2FA | `RotasRemovidasTest`: as 5 rotas respondem 404 |
| 1.1a | `GlobalExceptionHandler` passa a devolver o status do próprio Spring para rota inexistente (404), método não suportado (405) e tipo de conteúdo não suportado (415) | **Bug:** o handler genérico transformava essas exceções em 500; qualquer URL inexistente respondia 500 | Reproduzido pelo `RotasRemovidasTest` (500 em vez de 404); 2 testes novos no `GlobalExceptionHandlerTest` |
| 1.1b | `TotemConcurrencyTest` e `E2EWorkflowIntegrationTest` reescritos sobre o 2FA (etapa 1 → etapa 2 → token de sessão); testes de token reescritos sobre `validarToken`; novos testes de código inexistente/expirado nas duas etapas e etapa 2 sem foto | Preservar as garantias (uso único do código sob concorrência, código expirado recusado) que só eram testadas pela rota removida | `mvn test`: 116 testes passam |
| 1.2 | Criado `contracts/horas-turnos.json` (12 casos) e `CalculadoraExecucaoPenalTest` passa a lê-lo; os 4 testes avulsos de horas saíram | **Decisão do usuário:** vale a regra da *soma dos turnos* (cada turno conta só com início e fim; sem turno completo, vale entrada→saída; 2 casas). O backend já seguia essa regra; o painel do Delegado usa outra ("total menos almoço") e será alinhado na Fase 3 com o mesmo contrato | Os 12 casos passam no backend sem mudar a regra |
| 1.2a | `@Pattern` (HH:mm, 00:00–23:59) nos 4 horários de `CadastroRegistroTrabalhoRequest`; o service converte sem `try/catch` | **Bug:** horário mal formatado era engolido e gravado como 0 hora, sem erro. Agora é recusado na entrada com 422 | Novo teste parametrizado (`8h`, `25:00`, `08:60`, `oito horas`): era 201, agora 422. `mvn test`: 128 testes passam |
| 1.3 | Regra do CPF como função pura `domain.util.Cpf.isValido`; anotação `@CpfValido` em `CadastroUsuarioRequest`; contrato `contracts/cpf-casos.json` (5 válidos, 8 inválidos) | "Boundary Discipline": o CPF só era validado no painel; uma chamada direta à API gravava CPF com dígito errado | Contrato conferido com implementação independente em Python. Teste HTTP: CPF `529.982.247-26` era 201, agora 422. `mvn test`: 143 testes passam |
| 1.4a | `CodigoAcessoApenado.status` passa de `String` para o enum `StatusCodigoAcesso` (`ATIVO`, `USADO`, `CANCELADO`, `EXPIRADO`), com `@Enumerated(STRING)`; coluna e JSON iguais | "Make the illegal value impossible to write". Os 4 valores são todos os que o código já gravou, incluindo `EXPIRADO` do sistema legado (levantado no histórico do Git) | Novo teste de integração grava valores legados por SQL e confere que carregam. `mvn test`: 144 testes passam |
| 1.4b | `LogAcessoApenado.metodo` vira o enum `MetodoAcesso` (com conversor que grava o código histórico, ex. `2FA_ETAPA2_BIOMETRIA`) e `sucesso` vira booleano (conversor 1/0); a regra "método biométrico" passa a morar no enum; `countBySucesso` (sem uso) removido | Tipos impedem valores inválidos. O enum inclui os valores legados `CODIGO_ACESSO` (rota removida), `CODIGO` e `FACIAL` (sistema JavaFX), achados no histórico, para que linhas antigas continuem carregando | `MetodoAcessoTest`: os 8 códigos históricos vão e voltam, desconhecido falha de forma explícita. Teste de integração com valores legados gravados por SQL. JSON da auditoria igual. `mvn test`: 155 testes passam |
| — | ~~Pendente para 1.5:~~ o `AuditoriaService` tinha duas definições de "falha biométrica" (resolvido em 1.5a) | — | — |
| — | **Decisão:** horários (`RegistroDeTrabalho`, `DisponibilidadeInstituicao`) continuam `String` na entidade | Nunca foram validados (nem no legado); converter para `LocalTime` arriscaria quebrar a leitura ou perder dados de linhas antigas. A validação fica na entrada | — |
| 1.4c | Formato de horário numa classe única (`api.dto.validation.FormatoHorario`), usada pelo registro de trabalho e pela disponibilidade das instituições; `@Valid` na lista de disponibilidades | "Check the data where it enters": a disponibilidade aceitava qualquer texto como horário | Teste HTTP: horário `8h` na disponibilidade era 201, agora 422 em `disponibilidades[0].horaInicio1`. `mvn test`: 156 testes passam |
| 1.5a | Uma só regra de "falha biométrica" (`ehFalhaBiometrica`) para as estatísticas e para o nível de risco: toda falha biométrica (etapa 2, reconhecimento facial, `FACIAL` legado) é CRÍTICO | "One decision lives in one place". Decisão do usuário: "Toda falha biométrica é CRÍTICO" | Teste parametrizado com 6 métodos: falha de reconhecimento facial era ALERTA, agora CRÍTICO. `mvn test`: 162 testes passam |
| 1.5b | `AuditoriaService.listarLogs`: a busca por termo vira `contemTermo` (lista dos campos pesquisáveis + `anyMatch`); limite padrão nomeado | CRAP 17 → 5 (todas as funções do serviço ≤ 6) | Testes de fixação escritos antes (8 termos, 3 limites, filtro de falhas) passam antes e depois. `mvn test`: 174 testes passam |
| 1.5c | `TotemSecurityFilter`: a lista de IPs vira a classe pura `IpWhitelist`; `doFilterInternal` vira etapas nomeadas (`exigeVerificacao`, `bloquearRede`, `bloquearTerminal`); chave de terminal comparada em tempo constante | CRAP: `isIpPermitido` 17, `doFilterInternal` 14, `matchesCidr` 10 → todas as funções ≤ 7. Dois defeitos achados na leitura, ambos com `trust-forwarded-for=true`: (1) o CIDR resolvia nome de host por DNS (`InetAddress.getByName`), então um `X-Forwarded-For` com um domínio podia cair numa faixa liberada; (2) a página de bloqueio refletia o IP sem escape (HTML/JS injetável) | `IpWhitelistTest`: 29 regras fixadas antes de mexer; o caso do nome de host falhou antes da correção. `TotemSecurityFilterProxyTest` (`<script>` no cabeçalho e `localhost` no cabeçalho) falhou antes e passa depois. Mutator em `IpWhitelist`: 35/35 mortos, depois de 5 casos novos para os 4 sobreviventes. `mvn test`: 211 testes passam |
| 1.5d | `AdminAuthFilter`: o que a sessão do apenado pode ler vira a classe pura `PoliticaAcessoApenado` (rotas inteiras por regex, só GET, pena conferida pelo dono); `SecurityConfig` informa o dono da pena; remoção do prefixo `/api/v1` num só lugar (`RotaApi`) | CRAP: `isAcessoPermitidoApenado` 56, `isPenaDoUsuario` 30, `extrairPenaId` 20 → todas as funções ≤ 9,2. Dois pontos frouxos: (1) sem `PenaRepository` (fatias de teste, `required = false`) o filtro liberava qualquer pena; agora nega; (2) a regra comparava só o começo do caminho, então `/registros-trabalho/pena/{própria}/<qualquer coisa>` passava pelo filtro | `PoliticaAcessoApenadoTest` (26 casos). `SessaoApenadoSecurityTest`: o sufixo dava 404 (passava pelo filtro) e agora dá 403. Rotas usadas pelo Totem conferidas em `totemApi.ts`: as 4 continuam liberadas. Mutator na política: 6/6 mortos. `mvn test`: 243 testes passam |
| 1.5e | `domain/util`: `PasswordHasher.hash` usa `HexFormat` (some o laço manual de hexadecimal); `calcularHorasPorTurnos` usa o helper `minutosEntre` (a regra "só conta se os dois horários existem e o fim é depois do início" aparecia 3 vezes) | CRAP de `calcularHorasPorTurnos` 11 → 3; `PasswordHasher` não tinha teste | `PasswordHasherTest` com vetores conferidos no `hashlib` do Python, escrito antes da mudança; contrato `horas-turnos.json` protege o cálculo; caso de limite novo em `calcularDiasNecessarios` (sobrevivente do mutator). Mutator em `domain/util`: 83/83 mortos (linha de base: 64 mortos, 2 sobreviventes, 5 sem cobertura). `mvn test`: 261 testes passam |
| — | **Para decidir com o usuário:** senhas de admin em SHA-256 sem salt. Trocar por bcrypt exige aceitar os hashes antigos no login e regravá-los no novo formato | — | — |
| 1.5f | `PenaService.atualizar` dividido em `mesclarDados`, `recalcularPrazo` e `vincularOutras`; `cadastrar` usa os mesmos `recalcularPrazo` e `vincularOutras`; a fórmula de meses (`horasTotais / (horasSemanais × 4)`, antes em 3 lugares) vira `CalculadoraExecucaoPenal.estimarMeses` | CRAP de `atualizar` 182 → 2; todas as funções do serviço ≤ 6. "One decision lives in one place" | `PenaServiceTest` (11 testes Mockito, escritos antes e verdes no código antigo): campos mantidos e trocados, tipo em branco, lista vazia desvincula, término informado/estimado/vazio, ordem pena→código do apenado, ordem da exclusão. Único ajuste: `cadastrar` agora chama `findAllById` também com lista vazia (o Spring Data não faz consulta nesse caso). `mvn test`: 262 testes passam |
| 1.5g | `UsuarioService`: sai o construtor de 2 argumentos (sem uso) e os 4 desvios `!= null` que ele exigia no `excluir`; `copiarDados` (campos comuns a cadastro e atualização), `recusarCpfOuCodigoDeOutro` e `buscar` (a busca com USER_NOT_FOUND estava em 3 lugares) | CRAP: `atualizar` 72 → 4, `excluir` 42 → 2, `cadastrar` 12 → 3 | `UsuarioServiceTest` (12 testes Mockito, escritos antes e verdes no código antigo): mensagens e códigos de erro, curto-circuito da checagem de duplicidade, campos sobrescritos com nulo, nacionalidade e foto preservadas, administrador inalterado, ordem da exclusão. `mvn test`: 274 testes passam |
| 1.5h | `InstituicaoService`: sai o construtor de 3 argumentos (sem uso), que deixava `penaRepository` nulo e fazia o `excluir` pular a checagem de "instituição em uso"; cadastro e atualização usam os mesmos `aplicarDados` e `gravarDisponibilidades` (laço antes duplicado, dryer 0,91); listagem e busca usam `comDisponibilidades` (mapeamento antes duplicado) | CRAP: `atualizar`, `cadastrar` e `excluir` 20 → ≤ 3, `listarTodos` 12 → 1 | `InstituicaoServiceTest` (12 testes Mockito, escritos antes e verdes no código antigo). `mvn test`: 286 testes passam |
