---
assunto: como o backend autentica e autoriza (filtros, tokens, prazos, chave do terminal, lista de IPs)
leia-quando: for mexer em login, token, filtro, permissao de rota, CORS, auditoria de acesso ou nas propriedades `cpma.security.*` e `cpma.totem.*`
fontes:
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/security/SecurityConfig.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/security/AdminAuthFilter.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/security/TotemSecurityFilter.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/security/PoliticaAcessoApenado.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/security/IpWhitelist.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/service/TokenService.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/service/AuthService.java
  - cpma-backend/src/main/resources/application.properties
---

# Seguranca

O backend nao usa Spring Security (o `pom.xml` nao o traz). A protecao e feita por dois filtros de servlet, `AdminAuthFilter` e `TotemSecurityFilter`, e por um filtro de CORS, todos registrados em `SecurityConfig` ou como `@Component`. Este documento so descreve como funciona.

## Regras

- Quem fez a acao vem do token: `AdminAuthFilter` poe `AdminAutenticado` na requisicao, e o controller o recebe com `@RequestAttribute(AdminAutenticado.ATRIBUTO)`. Nao use `adminId` do corpo. Para deixar rastro de outra acao, acrescente um valor em `AcaoAdministrativa` e grave um `EventoAdministrativo` na mesma transacao. Nenhuma tela le essa tabela ainda.
- Os padroes de URL do `AdminAuthFilter` ficam em `SecurityConfig.adminAuthFilterRegistration`, com e sem o prefixo `/api/v1`. Rota de controller nova que nao esteja nesses padroes fica sem token. Atualize a lista e prove com um teste de controller ou de seguranca.
- `AdminAuthFilter` atua pelos padroes de URL registrados; `TotemSecurityFilter` recebe toda requisicao e decide pelo caminho, sem o prefixo, via `RotaApi.semPrefixo`. Mudanca nessa decisao pede teste com servidor embutido, porque o `MockMvc` nao passa pelo Tomcat.
- Quem pode o que:

| Rota | Filtro que atua | Exige |
|---|---|---|
| `/auth/*`, `/totem/status` | nenhum (status e isento de IP e chave) | nada |
| `/usuarios`, `/penas`, `/instituicoes`, `/registros-trabalho`, `/auditoria` | `AdminAuthFilter` | token `ADMIN`; token `APENADO_SESSION` so onde `PoliticaAcessoApenado` permite |
| `/totem/codigo-temporario` | `AdminAuthFilter` | token `ADMIN` (sem IP e sem chave) |
| `/totem/etapa1/*`, `/totem/etapa2/*` | `TotemSecurityFilter` | IP liberado e `X-Totem-Terminal-Key`; sem JWT |
| `/totem/reconhecer` | os dois filtros | token `ADMIN`, IP liberado e chave |

- `PoliticaAcessoApenado.permite`: so GET, so com `usuarioId` no token, e a rota inteira precisa casar com os padroes. Rota de pena vale se `PenaRepository` disser que o dono e o mesmo usuario do token.
- Tokens (`TokenService`): `ADMIN` dura o numero de horas de `cpma.security.jwt.expiration-hours` (24 no padrao do arquivo); `APENADO_SESSION` dura 30 minutos, fixo no codigo. Claims do apenado: `usuarioId`, `usuarioNome`, `codigo`. O `type` decide o perfil.
- `TokenService.validarToken` lanca `DomainException` (`TOKEN_REQUIRED`, `TOKEN_EXPIRED`, `INVALID_TOKEN`), mas `AdminAuthFilter` captura qualquer erro e responde `INVALID_TOKEN`. Falta de cabecalho responde `AUTH_REQUIRED`.
- Segredos vem de variavel de ambiente: `CPMA_JWT_SECRET` (propriedade `cpma.security.jwt.secret`), `CPMA_TOTEM_TERMINAL_KEY` (`cpma.totem.terminal-key`), `CPMA_TOTEM_ALLOWED_IPS` (`cpma.totem.allowed-ips`), `CPMA_DB_USER` e `CPMA_DB_PASS`. Nunca escreva valor deles em codigo, teste novo, log ou documento.
- `cpma.totem.ip-filter-enabled` liga a lista de IPs. `cpma.security.trust-forwarded-for` decide se `X-Forwarded-For` conta como IP do cliente; desligado, vale `getRemoteAddr`.
- `IpWhitelist` aceita IP exato, `*`, `localhost`, prefixo `.*` e faixa CIDR. Nome de host nunca e resolvido por DNS.
- A chave do terminal e comparada em tempo constante (`MessageDigest.isEqual` em `TotemSecurityFilter`). Chave ausente nunca vale.
- Senha de administrador: `PasswordHasher.hash` e `PasswordHasher.matches`. `AuthService.login` aceita CPF so com digitos e, se nao achar, o texto como veio. `DataInitializer` cria, na subida, o administrador inicial e os tipos de instituicao.
- CORS: `SecurityConfig.corsFilterRegistration` libera `Authorization`, `Content-Type`, `X-Totem-Terminal-Key`, `Accept`, `Origin` e `X-Requested-With`. Cabecalho novo enviado por um front precisa entrar nessa lista.

## Fluxo

1. Painel: `POST /auth/login` -> `LoginResponse.token`; `cpma-desktop-delegado/src-web/services/api.ts` envia `Authorization: Bearer` e, nas rotas `/totem`, tambem `X-Totem-Terminal-Key`. Um 401 fora de `/auth/` encerra a sessao do painel.
2. Totem: etapa 1 e etapa 2 com IP e chave (`cpma-desktop-totem/src-web/services/totemApi.ts`); a etapa 2 devolve `tokenSessao` (`APENADO_SESSION`) usado so nos GET do prontuario.
3. Toda recusa de rede ou de chave grava `LogAcessoApenado` (`MetodoAcesso.REDE_NAO_AUTORIZADA`, `MetodoAcesso.TERMINAL_NAO_AUTORIZADO`) por `TotemSecurityFilter.registrarLogTentativa`. Falha ao gravar o log e ignorada.
4. O painel guarda a chave do terminal no proprio codigo (`api.ts`). Trocar `cpma.totem.terminal-key` exige acertar o painel e a configuracao do modal do totem (`ConfigServidorModal.tsx`).

## Armadilhas

- Ha dois formatos de erro: o dos filtros (`error`, `mensagem`) e o do handler (`message`). Detalhes em [api.md](api.md).
- `@WebMvcTest` so aplica os filtros importados com `@Import`: `SecurityConfig` traz o `AdminAuthFilter` e `TotemSecurityFilter` entra sozinho. Os `*ControllerTest` que nao os importam testam a rota sem autenticacao; o que prova a protecao sao os testes de seguranca listados abaixo.
- `AdminAuthFilter` recebe um `PenaRepository` opcional; sem ele nenhuma pena tem dono e nada e liberado ao apenado.
- Subir o backend aplica as migracoes no banco de `CPMA_DB_URL`; veja [banco-e-migracoes.md](banco-e-migracoes.md).

## Como provar

- Matriz de rotas do apenado: `PoliticaAcessoApenadoTest` e `SessaoApenadoSecurityTest` (inclui o prefixo `/api/v1`).
- Filtro do totem (IP, CIDR, chave, preflight): `TotemSecurityFilterTest`, `TotemSecurityFilterProxyTest`, `IpWhitelistTest`.
- `/totem/reconhecer` por tipo de token: `ReconhecimentoFacialSecurityTest`.
- Tokens: `TokenServiceTest`. Login e redefinicao: `AuthServiceTest`, `AuthControllerTest`. Hash: `PasswordHasherTest`.
- Concorrencia no uso unico do codigo (precisa de banco): `TotemConcurrencyTest`. Ver [testes.md](testes.md) e [totem-e-acesso.md](totem-e-acesso.md).
