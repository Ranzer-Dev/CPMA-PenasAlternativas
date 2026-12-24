---
assunto: como o backend autentica e autoriza (filtros, tokens, prazos, chave do terminal, lista de IPs)
leia-quando: for mexer em login, token, filtro, permissao de rota, CORS, auditoria de acesso ou nas propriedades `cpma.security.*` e `cpma.totem.*`
fontes:
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/security/SecurityConfig.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/security/AdminAuthFilter.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/security/TotemSecurityFilter.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/security/PoliticaAcessoApenado.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/security/IpWhitelist.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/security/PainelNaRedeFilter.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/service/TokenService.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/service/AuthService.java
  - cpma-backend/src/main/resources/application.properties
---

# Seguranca

O backend nao usa Spring Security (o `pom.xml` nao o traz). A protecao e feita por tres filtros de servlet, `PainelNaRedeFilter`, `AdminAuthFilter` e `TotemSecurityFilter`, e por um filtro de CORS, todos registrados em `SecurityConfig` ou como `@Component`. Este documento so descreve como funciona.

## Regras

- Quem fez a acao vem do token: `AdminAuthFilter` poe `AdminAutenticado` na requisicao, e o controller o recebe com `@RequestAttribute(AdminAutenticado.ATRIBUTO)`. Nao use `adminId` do corpo. Nos servicos que nao recebem o admin por parametro, `RegistroDeEventos.adminDaRequisicao` le o mesmo atributo; o `adminId` do corpo so vale fora de uma rota do painel (testes de servico). Para deixar rastro de outra acao, acrescente um valor em `AcaoAdministrativa` e chame `RegistroDeEventos.registrar` na mesma transacao (B19). Hoje gravam: cadastro e edicao de apenado (campos trocados, foto so como "trocada"/"removida", CPF mascarado), cadastro e edicao de pena (antes e depois), codigo do totem gerado (sem o numero), administrador criado, senha trocada ou redefinida, e as exclusoes. A auditoria do painel mostra em "Acoes dos administradores" (`GET /auditoria/eventos`). Campo editavel novo precisa entrar em `UsuarioService.camposDoEvento` ou em `PenaService.paraOEvento`: o evento de edicao so e gravado quando esse conteudo muda. Compare o valor inteiro e mascare so ao escrever. Testes: `AcoesDoAdministradorTest`, `UsuarioServiceTest` e `PenaServiceTest`.
- Os padroes de URL do `AdminAuthFilter` ficam em `SecurityConfig.adminAuthFilterRegistration`, com e sem o prefixo `/api/v1`. Rota de controller nova que nao esteja nesses padroes fica sem token. Atualize a lista e prove com um teste de controller ou de seguranca.
- `AdminAuthFilter` atua pelos padroes de URL registrados; `TotemSecurityFilter` recebe toda requisicao e decide pelo caminho que o Tomcat ja decodificou (`RotaApi.daRequisicao`), nunca pela URI crua, que aceita `%74otem` e `;x=1`. Mudanca nessa decisao pede teste com servidor embutido (`TotemSecurityFilterTomcatTest`), porque o `MockMvc` nao passa pelo Tomcat.
- Quem pode o que:

| Rota | Filtro que atua | Exige |
|---|---|---|
| `/auth/*` | `PainelNaRedeFilter` | IP em `cpma.painel.allowed-ips`; sem token |
| `/totem/status` | nenhum | nada. Nao confere chave nem IP: por isso a chave e conferida em `/totem/terminal`, e nao aqui, para nao virar teste de chave aberto a qualquer IP |
| `/usuarios`, `/penas`, `/instituicoes`, `/registros-trabalho`, `/auditoria` | `AdminAuthFilter` | token `ADMIN` vindo de IP em `cpma.painel.allowed-ips`; token `APENADO_SESSION` so onde `PoliticaAcessoApenado` permite |
| `/totem/codigo-temporario` | `AdminAuthFilter` | token `ADMIN` (sem IP e sem chave) |
| `/totem/etapa1/*`, `/totem/etapa2/*`, `/totem/terminal` | `TotemSecurityFilter` | IP liberado e `X-Totem-Terminal-Key`; sem JWT |
| `/totem/reconhecer` | os dois filtros | token `ADMIN` e IP liberado; sem chave do terminal, porque quem chama e o painel (B47) |

- `PoliticaAcessoApenado.permite`: so GET, so com `usuarioId` no token, e a rota inteira precisa casar com os padroes. Rota de pena vale se `PenaRepository` disser que o dono e o mesmo usuario do token.
- Tokens (`TokenService`): `ADMIN` dura o numero de horas de `cpma.security.jwt.expiration-hours` (24 no padrao do arquivo); `APENADO_SESSION` dura 5 minutos, fixo no codigo (B17). Claims do apenado: `usuarioId`, `usuarioNome`, `codigo`. O `type` decide o perfil.
- Sessao do administrador revogavel (B16): o token `ADMIN` leva o claim `versao` (`Administrador.versaoSessao`, coluna da `V8`; token sem o claim vale 0). A cada pedido o `AdminAuthFilter` confere com `AdministradorRepository.versaoDaSessao`; diferente, ou administrador removido, responde 401 `SESSION_REVOKED` e o painel volta ao login. Trocar ou redefinir a senha (`AuthService.definirSenha`) chama `encerrarSessoes`. Nos `@WebMvcTest`, sem JPA, todo administrador vale na versao 0 (`SecurityConfig.versaoDaSessao`). Teste: `SessaoDoAdminTest`.
- `TokenService.validarToken` lanca `DomainException` (`TOKEN_REQUIRED`, `TOKEN_EXPIRED`, `INVALID_TOKEN`), e `AdminAuthFilter` repassa esse codigo no 401 (B67); outro erro vira `INVALID_TOKEN`. Falta de cabecalho responde `AUTH_REQUIRED`.
- Segredos vem de variavel de ambiente: `CPMA_JWT_SECRET` (propriedade `cpma.security.jwt.secret`; sem ela, `TokenService` sorteia um a cada inicio e as sessoes abertas caem), `CPMA_TOTEM_TERMINAL_KEY` (`cpma.totem.terminal-key`), `CPMA_TOTEM_ALLOWED_IPS` (`cpma.totem.allowed-ips`), `CPMA_DB_USER` e `CPMA_DB_PASS`. Nunca escreva valor deles em codigo, teste novo, log ou documento.
- `cpma.totem.ip-filter-enabled` liga a lista de IPs. Vale sempre o IP da conexao (`getRemoteAddr`), como no `PainelNaRedeFilter`: `X-Forwarded-For` e do cliente e nao conta. A opcao `cpma.security.trust-forwarded-for` saiu (B69); nao ha proxy na instalacao. Se um dia houver, o proxy confiavel precisa ser configurado pelo IP e o cabecalho lido da direita para a esquerda.
- `IpWhitelist` aceita IP exato, `*`, `localhost`, prefixo `.*` e faixa CIDR. Nome de host nunca e resolvido por DNS.
- A chave do terminal e comparada em tempo constante (`MessageDigest.isEqual` em `TotemSecurityFilter`). Chave ausente nunca vale.
- Senha de administrador: `PasswordHasher.hash` e `PasswordHasher.matches`. `AuthService.login` aceita CPF so com digitos e, se nao achar, o texto como veio. `DataInitializer` cria, na subida, so os tipos de instituicao.
- Conta de administrador: nenhuma nasce com o sistema. Com a tabela vazia, o painel abre a tela de primeiro acesso (`AuthService.primeiroAcesso`), que so funciona ate existir a primeira conta. A senha que versoes antigas criavam (`SENHA_PUBLICA`) nunca da token: o login responde `SENHA_PADRAO` e o painel abre a troca. A migracao `V5` apagou a resposta secreta publica; sem resposta, `redefinirSenha` sempre recusa.
- Quem erra senha ou resposta 5 vezes em 5 minutos fica bloqueado pelo CPF (`LimiteDeTentativas`, em memoria: zera ao reiniciar o servidor).
- Rede: a instalacao padrao e um PC so, e `server.address` e `127.0.0.1`. Para servidor e totem em maquinas diferentes: `CPMA_SERVER_ADDRESS=0.0.0.0`, o IP do totem em `CPMA_TOTEM_ALLOWED_IPS`, uma `CPMA_TOTEM_TERMINAL_KEY` propria e a porta 8080 aberta no firewall so para ele. Painel em outro PC entra em `CPMA_PAINEL_ALLOWED_IPS`. Nesse caso o codigo, a foto e o prontuario passam pela rede sem criptografia (nao ha `server.ssl`, B18): use so cabo direto ou rede exclusiva do CPMA, com IP fixo. TLS com certificado proprio fica para quando houver duas maquinas. No PC unico o trafego nao sai do `127.0.0.1` (`AcessoDoPainelTest` confere `server.address`).
- CORS: `SecurityConfig.corsFilterRegistration` libera `Authorization`, `Content-Type`, `X-Totem-Terminal-Key`, `Accept`, `Origin` e `X-Requested-With`. Cabecalho novo enviado por um front precisa entrar nessa lista.

## Fluxo

1. Painel: `POST /auth/login` -> `LoginResponse.token`; `cpma-desktop-delegado/src-web/services/api.ts` envia `Authorization: Bearer` e nunca `X-Totem-Terminal-Key`. Um 401 fora de `/auth/` encerra a sessao do painel.
2. Totem: etapa 1 e etapa 2 com IP e chave (`cpma-desktop-totem/src-web/services/totemApi.ts`); a etapa 2 devolve `tokenSessao` (`APENADO_SESSION`) usado so nos GET do prontuario.
3. Toda recusa de rede ou de chave grava `LogAcessoApenado` (`MetodoAcesso.REDE_NAO_AUTORIZADA`, `MetodoAcesso.TERMINAL_NAO_AUTORIZADO`) por `TotemSecurityFilter.registrarLogTentativa`, no maximo 5 por IP a cada minuto do relogio e 100 IPs por minuto (`LimiteDeRegistros`, B71); o resto da resposta nao muda. Falha ao gravar o log e ignorada.
4. So o totem conhece a chave do terminal. Trocar `cpma.totem.terminal-key` exige acertar so a configuracao do modal do totem (`ConfigServidorModal.tsx`); o painel nao muda. Antes o painel tinha a chave padrao no codigo e a identificacao facial quebrava com a chave trocada (B47).

## Armadilhas

- Ha dois formatos de erro: o dos filtros (`error`, `mensagem`) e o do handler (`message`). Detalhes em [api.md](api.md).
- `@WebMvcTest` so aplica os filtros importados com `@Import`: `SecurityConfig` traz o `AdminAuthFilter` e `TotemSecurityFilter` entra sozinho. Os `*ControllerTest` que nao os importam testam a rota sem autenticacao; o que prova a protecao sao os testes de seguranca listados abaixo.
- `AdminAuthFilter` recebe um `PenaRepository` opcional; sem ele nenhuma pena tem dono e nada e liberado ao apenado.
- Subir o backend aplica as migracoes no banco de `CPMA_DB_URL`; veja [banco-e-migracoes.md](banco-e-migracoes.md).

## Como provar

- Matriz de rotas do apenado: `PoliticaAcessoApenadoTest` e `SessaoApenadoSecurityTest` (inclui o prefixo `/api/v1`).
- Filtro do totem (IP, CIDR, chave, preflight): `TotemSecurityFilterTest`, `TotemSecurityFilterProxyTest`, `IpWhitelistTest`.
- `/totem/reconhecer` por tipo de token: `ReconhecimentoFacialSecurityTest`.
- Painel fechado para a rede e conta antiga (precisa de banco): `AcessoDoPainelTest`. Limite: `LimiteDeTentativasTest`. Telas: `cpma-desktop-delegado/src-web/components/SenhaView.test.tsx`.
- Tokens: `TokenServiceTest`. Login e redefinicao: `AuthServiceTest`, `AuthControllerTest`. Hash: `PasswordHasherTest`.
- Concorrencia no uso unico do codigo (precisa de banco): `TotemConcurrencyTest`. Ver [testes.md](testes.md) e [totem-e-acesso.md](totem-e-acesso.md).
