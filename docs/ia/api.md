---
assunto: rotas REST do backend, formato de erro e regras de nulo e vazio nas edicoes
leia-quando: for criar, mudar ou chamar uma rota, DTO, codigo de erro ou um PUT
fontes:
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/controller/PenaController.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/controller/TotemController.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/exception/GlobalExceptionHandler.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/service/PenaService.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/service/UsuarioService.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/service/InstituicaoService.java
  - contracts/prontuario-apenado.json
---

# API REST

Base: `http://host:8080/api/v1` (propriedade `server.servlet.context-path`). Sete controllers em `cpma-backend/src/main/java/br/gov/sp/cpma/api/controller/`. Quem pode chamar cada rota esta em [seguranca.md](seguranca.md); os nomes dos termos, em `docs/glossario.md`.

Legenda de acesso: ANON sem credencial; ADMIN token `ADMIN`; APENADO token de sessao, so GET e so no proprio dado; TOTEM IP liberado mais `X-Totem-Terminal-Key`.

## Regras

- Rota nova sob `/usuarios`, `/penas`, `/instituicoes`, `/registros-trabalho` ou `/auditoria` ja nasce protegida (ADMIN). Rota nova sob `/totem` ou `/auth` so e protegida se entrar nos padroes de `SecurityConfig.adminAuthFilterRegistration` ou nas regras de `TotemSecurityFilter`.
- Apenado so le com GET, e so as rotas listadas em `PoliticaAcessoApenado`. Rota nova que o totem precise chamar exige mudar essa classe e provar em `SessaoApenadoSecurityTest`.
- Toda recusa de regra de negocio e `DomainException(codigo, mensagem, status)`. Codigos sao parte do contrato: as telas leem `code` (o painel trata `PENA_JA_CADASTRADA`).
- Campos do JSON saem com os mesmos nomes dos DTOs; `DtoJsonContratoTest` fixa nomes, aliases e padroes.
- Rotas removidas devem continuar 404: `RotasRemovidasTest` lista quais.

## Rotas

PAINEL: sem token, mas so dos IPs de `cpma.painel.allowed-ips` (403 `PAINEL_FORA_DA_REDE`, que vale tambem para token `ADMIN`). As rotas `/auth/*` com senha ou resposta respondem 429 `TOO_MANY_ATTEMPTS` depois de 5 erros no mesmo CPF em 5 minutos.

| Metodo e caminho | Acesso | Corpo e resposta |
|---|---|---|
| POST `/auth/login` | PAINEL | `LoginRequest` -> `LoginResponse` com token; 401 `INVALID_CREDENTIALS`; 403 `SENHA_PADRAO` (a conta ainda usa a senha publicada: so `/auth/trocar-senha` resolve) |
| GET e POST `/auth/primeiro-acesso` | PAINEL | GET `{pendente}`; POST `PrimeiroAcessoRequest` -> 201 `LoginResponse`; 409 `ADMIN_JA_EXISTE` se ja houver administrador |
| POST `/auth/trocar-senha` | PAINEL | `TrocarSenhaRequest` (com a senha atual); 401 `INVALID_CREDENTIALS`; 422 `SENHA_FRACA` |
| POST `/auth/redefinir-senha` | PAINEL | `RedefinirSenhaRequest`; 404 `ADMIN_NOT_FOUND`, 401 `INVALID_SECRET_ANSWER` |
| POST `/usuarios` | ADMIN | `CadastroUsuarioRequest` -> 201 `UsuarioResponse`; 409 `CPF_ALREADY_EXISTS`; 404 `ADMIN_NOT_FOUND`. CPF com ou sem pontos: grava e devolve so os numeros. `codigo` pode se repetir. Foto nova e conferida antes de gravar (`FotoDoApenado`, fora da transacao): 422 `PHOTO_TOO_LARGE` (mais de 3 milhoes de caracteres), `PHOTO_INVALID` (nao e imagem) ou `PHOTO_NO_FACE`. Servico facial fora: grava e devolve `avisoFoto` (B46). O painel reduz a foto de arquivo para 640 px (`cpma-desktop-delegado/src-web/utils/reduzirFoto.ts`) |
| GET `/usuarios` | ADMIN | lista de `UsuarioListaResponse`: sem `foto`, com `temFoto` (B45). A foto so vem em GET `/usuarios/{id}` |
| GET `/usuarios/{id}` | ADMIN; APENADO se for o proprio id | ADMIN: `UsuarioResponse`. APENADO: `UsuarioDoTotemResponse` (`idUsuario`, `codigo`, `nome`, `cpf` mascarado, `foto`; contrato `contracts/prontuario-apenado.json`). 404 `USUARIO_NOT_FOUND` |
| PUT `/usuarios/{id}` | ADMIN | mesmo corpo do POST, mais `versao` obrigatoria (a que o formulario abriu; ausente: 422), com a mesma conferencia da foto nova; 409 se o CPF for de outro apenado; 409 `EDICAO_DESATUALIZADA` se o apenado foi gravado depois (outra edicao ou cadastro de pena) ou se duas edicoes chegam juntas (B59). A resposta traz a `versao` nova; `GET /usuarios` e `GET /usuarios/{id}` tambem a trazem |
| DELETE `/usuarios/{id}` | ADMIN | 204; 409 `APENADO_COM_JORNADA`; apaga penas e codigos, solta os logs de acesso e grava `evento_administrativo` |
| POST `/instituicoes` | ADMIN | `CadastroInstituicaoRequest` (com `disponibilidades`) -> 201 `InstituicaoResponse`; 404 `TIPO_INSTITUICAO_NOT_FOUND`; 409 `INSTITUICAO_DUPLICADA` se ja houver outra com o mesmo nome na mesma cidade (sem diferenca de maiusculas e espacos; cidade ausente conta como vazia; B65) |
| GET `/instituicoes` | ADMIN | lista ordenada por nome |
| GET `/instituicoes/{id}` | ADMIN | `InstituicaoResponse`; 404 `INSTITUICAO_NOT_FOUND` |
| PUT `/instituicoes/{id}` | ADMIN | mesmo corpo do POST; 409 `INSTITUICAO_DUPLICADA` se o novo nome e cidade forem os de outra |
| DELETE `/instituicoes/{id}` | ADMIN | 204; 409 `INSTITUICAO_IN_USE` se houver pena ligada |
| POST e GET `/instituicoes/tipos` | ADMIN | `CadastroTipoInstituicaoRequest` -> 201 `TipoInstituicaoResponse`; 409 `TIPO_INSTITUICAO_DUPLICADO` se o tipo ja existir (sem diferenca de maiusculas e espacos; B65); GET lista |
| POST `/penas` | ADMIN | `CadastroPenaRequest` -> 201 `PenaResponse`; 404 `USUARIO_NOT_FOUND`, `INSTITUICAO_NOT_FOUND`; 409 `PENA_JA_CADASTRADA` |
| GET `/penas` | ADMIN | todas as penas |
| GET `/penas/{id}` | ADMIN | 404 `PENA_NOT_FOUND` |
| PUT `/penas/{id}` | ADMIN | `CadastroPenaRequest` sem `@Valid`; ver "Edicoes" |
| DELETE `/penas/{id}` | ADMIN | 204; 409 `PENA_COM_JORNADA`; grava `evento_administrativo` |
| GET `/penas/usuario/{usuarioId}` | ADMIN; APENADO se for o proprio id | lista por `dataInicio` decrescente |
| GET `/penas/{id}/resumo` | ADMIN; APENADO se for dono da pena | `ResumoCumprimentoResponse` |
| POST `/penas/estimativa` | ADMIN | `EstimativaPenaRequest` -> `EstimativaPenaResponse` |
| POST `/registros-trabalho` | ADMIN | `CadastroRegistroTrabalhoRequest` -> 201 `RegistroLancadoResponse` (o registro mais `aviso`, nulo se o dia nao passou de 8 h); erros abaixo |
| DELETE `/registros-trabalho/{id}` | ADMIN | 204; 404 `REGISTRO_NOT_FOUND`; guarda quem apagou em `evento_administrativo` |
| GET `/registros-trabalho/pena/{penaId}` | ADMIN; APENADO se for dono | lista por data decrescente |
| GET `/registros-trabalho/pena/{penaId}/resumo` | ADMIN; APENADO se for dono | mesmo resumo de `/penas/{id}/resumo` |
| GET `/registros-trabalho/pena/{penaId}/mes/{ano}/{mes}` | ADMIN; APENADO se for dono | lista do mes |
| GET `/auditoria/logs` | ADMIN | query opcional `limite` (padrao 150), `termo`, `apenasFalhas` -> `LogAuditoriaDTO`, mais novos primeiro. Filtro e limite rodam no banco (`LogAcessoApenadoRepository.buscar`, B68): o termo e texto literal (`%` e `_` nao sao curinga) e procura em nome e CPF do apenado, codigo tentado, mensagem e codigo do metodo |
| GET `/auditoria/eventos` | ADMIN | query opcional `limite` (padrao 150, maximo 500) -> `EventoAdministrativoDTO`, mais recente primeiro (B19) |
| GET `/auditoria/estatisticas` | ADMIN | `EstatisticasAuditoriaDTO`, contado no banco (B68). Falha biometrica: metodo biometrico ou mensagem com "biometric" ou "rosto", a mesma regra do risco CRITICO |
| GET `/totem/status` | ANON, sem filtro de IP | `status`, `service`, `database`, so com o banco respondendo (`SaudeDoBanco`, `SELECT 1`); banco fora: 503 `DATABASE_UNAVAILABLE` (B61). A espera por conexao e de 3 s (`spring.datasource.hikari.connection-timeout`) |
| GET `/totem/terminal` | IP liberado e `X-Totem-Terminal-Key` | 200 `{terminalAutorizado: true}`; o filtro recusa antes com 403 `UNAUTHORIZED_NETWORK_IP` ou `UNAUTHORIZED_TERMINAL_DEVICE`. Usada pelo "Testar Conexão" do totem (B61) |
| POST `/totem/codigo-temporario` | ADMIN | `GerarCodigoAcessoRequest` (`minutosValidade` ausente ou <=0 vale 60) -> 201 `CodigoAcessoResponse`. O administrador do codigo e o do token; o `adminId` do corpo e ignorado (B19) |
| POST `/totem/etapa1/validar-codigo` | TOTEM | `ValidarCodigoEtapa1Request`; 400 `INVALID_OR_EXPIRED_CODE`, `USER_PHOTO_NOT_REGISTERED`; 429 `TOO_MANY_ATTEMPTS` (tambem na etapa 2) |
| POST `/totem/etapa2/validar-biometria` | TOTEM | `ValidarBiometriaEtapa2Request` -> `ValidarAcessoResponse` com `tokenSessao`; 403 `BIOMETRIA_MISMATCH` |
| POST `/totem/reconhecer` | ADMIN e IP liberado (sem chave do terminal) | `ReconhecimentoFacialRequest`; 200 tambem quando nao reconhece |

Erros de `POST /registros-trabalho`: 404 `PENA_NOT_FOUND`; 422 `DATA_FUTURA`, `DATA_ANTERIOR_A_PENA`, `HORARIOS_FORA_DE_ORDEM`, `ALMOCO_INCOMPLETO`, `JORNADA_SEM_HORAS`; 409 `JORNADA_SOBREPOSTA`, `PENA_CONCLUIDA`; 422 `INSTITUICAO_FORA_DA_PENA`. `POST` e `PUT /penas`: 422 `HORAS_INVALIDAS`, `TERMINO_ANTES_DO_INICIO`; so no `PUT`, 409 `HORAS_ABAIXO_DO_CUMPRIDO`, `INICIO_DEPOIS_DE_JORNADA`. Etapa 2 e reconhecimento: 422 `BIOMETRIC_PHOTO_INVALID`, 502 `BIOMETRIC_SERVICE_ERROR` e 503 `BIOMETRIC_SERVICE_UNAVAILABLE` vem de `BiometriaClientService`. Regras de jornada: [jornada-e-datas.md](jornada-e-datas.md). Fluxo do totem: [totem-e-acesso.md](totem-e-acesso.md).

Servico facial (`cpma-facial-service/app/main.py`, so `127.0.0.1:8001`): GET `/health`, GET `/camera/stream`, GET `/camera/capture`, POST `/camera/release`, POST `/detect`, POST `/compare`. O backend chama so `/compare`, contrato em `contracts/facial-compare.json`.

## Formato de erro

- `StandardApiError` (handler e `DomainException`): `status`, `code`, `message`, `timestamp`, `errors[{field,message}]` (so em validacao).
- `GlobalExceptionHandler`: validacao 422 `VALIDATION_FAILED`; corpo ilegivel ou data impossivel 400 `MALFORMED_REQUEST`; texto acima do limite do Jackson (foto enorme) 413 `PAYLOAD_TOO_LARGE`; rota inexistente, metodo e tipo de conteudo com o status do Spring.
- Tamanho dos textos (B60): os pedidos de cadastro levam `@Size` com os limites das colunas (`cpma-backend/src/main/java/br/gov/sp/cpma/api/dto/validation/Tamanho.java`: 255, CEP 10, UF 2) e as listas nao aceitam item nulo. Passar do limite responde 422 `VALIDATION_FAILED` com o campo em `errors`, antes de chegar ao banco. O `PUT /penas/{id}` e parcial e valida so o grupo `SoTamanho`. Coluna de texto nova precisa do `@Size` no pedido. Teste: `TamanhoDosCamposTest`.
- Parametro que nao converte (`/penas/abc`, mes 13): 400 `INVALID_PARAMETER`. Recusa do banco (`DataIntegrityViolationException`): 409 `DUPLICATE_RECORD` (valor repetido), 409 `RECORD_IN_USE` (item ligado a outro) ou 422 `INVALID_DATA`.
- Qualquer outra excecao: 500 `INTERNAL_SERVER_ERROR` com texto fixo. Nunca devolva `ex.getMessage()`: traz SQL. A causa vai para o arquivo de log, `cpma-backend/logs/cpma-backend.log` (`CPMA_LOG_FILE` muda o lugar).
- O detalhe do PostgreSQL, que traria o CPF repetido, fica desligado no driver (`logServerErrorDetail`).
- Filtros (`AdminAuthFilter`, `TotemSecurityFilter`) respondem outro formato: `status`, `error`, `code`, `mensagem`. Os dois fronts leem `message`, `mensagem` e `error`.
- Codigos dos filtros: `AUTH_REQUIRED`, `TOKEN_EXPIRED` (token vencido), `INVALID_TOKEN`, `SESSION_REVOKED` (senha trocada ou administrador removido, 401), `ACCESS_DENIED`, `FORBIDDEN`, `UNAUTHORIZED_NETWORK_IP`, `UNAUTHORIZED_TERMINAL_DEVICE`.
- Codigos em MAIUSCULAS_COM_SUBLINHADO, misturando portugues e ingles. Apenado inexistente e `USUARIO_NOT_FOUND` em todos os services (B67; antes `USER_NOT_FOUND` em `UsuarioService` e `TotemService`). Copie o codigo existente para o mesmo caso. Mensagens dos services vao sem acento.

## Edicoes: nulo e vazio

| Recurso | Campo nulo ou ausente no PUT |
|---|---|
| Apenado (`UsuarioService.atualizar`) | Copia e apaga os textos, a data de nascimento incluida. Excecoes: `foto` nula mantem e em branco remove (o painel so manda vazia depois do botao "Remover", `FormUsuario.fotoRemovida`; B20); `nacionalidade` nula mantem. `adminId` e exigido mas nao e usado |
| Instituicao (`InstituicaoService.atualizar`) | Copia os campos; `disponibilidades` nula ou ausente mantem as gravadas, `[]` apaga todas (B64) |
| Pena (`PenaService.atualizar`) | Nulo mantem (`tipoPena` em branco tambem). `dataTermino` informada vale; nula recalcula a partir do inicio e das horas. `outrasInstituicoesIds` nula mantem, `[]` limpa, e id que nao existe responde 404 `INSTITUICAO_NOT_FOUND` com os ids, no cadastro e na edicao (B58). `usuarioId` e ignorado |
| Registro de trabalho | Sem PUT. Horario vazio `""` equivale a ausente |

## Armadilhas

- A semantica de nulo muda por recurso. Antes de mexer num PUT ou num formulario, leia esta tabela e o teste do service.
- `PUT /penas` nao passa por `@Valid`; limites de horas e datas sao conferidos em `PenaService`, no cadastro e na edicao.
- `terminalId` das etapas 1 e 2 e aceito e nao e gravado em lugar nenhum.
- `GET /usuarios` nao traz a foto (`UsuarioRepository.listarSemFoto` nem a le do banco). A ficha (`DetalheApenadoView`) e a edicao (`CadastroUsuarioView.preencherParaEdicao`) buscam o apenado pelo id; na edicao, foto que o delegado nao mexeu nao e enviada.
- O prontuario que o totem consome tem contrato em `contracts/prontuario-apenado.json`; mudar `UsuarioResponse` ou `PenaResponse` exige rodar `ProntuarioContratoTest` e os testes do totem.
- Horario da jornada (`POST /registros-trabalho`) aceita so `HH:mm` ou vazio (`FormatoHorario.REGEX_JORNADA`): segundos dao 422, porque a minutagem os descartaria (B57). Horario de atendimento da instituicao aceita `HH:mm`, `HH:mm:ss` ou vazio (`FormatoHorario.REGEX`), e e guardado como texto. A resposta da jornada sai sempre `HH:mm`.
- O painel le erros em `cpma-desktop-delegado/src-web/services/api.ts` (`erroDaResposta`); mudar o formato quebra as duas telas.

## Como provar

- Rotas e status: o `*ControllerTest` do recurso em `cpma-backend/src/test/java/br/gov/sp/cpma/` (sem banco).
- Formato de erro: `GlobalExceptionHandlerTest`; com banco, `ErrosDaApiTest`. Nomes de campo: `DtoJsonContratoTest`. Rotas removidas: `RotasRemovidasTest`.
- Idempotencia e edicao de pena: `PenaServiceTest`, `PenaIdempotenciaTest` (precisa de banco). Prontuario: `ProntuarioContratoTest`.
- Mais em [testes.md](testes.md).
