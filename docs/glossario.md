# Glossário do domínio CPMA

Termos usados no código, na API e nas telas, com o nome técnico correspondente. Mantido conforme a prática "Model the Domain" da skill `ub-mode`. Quando um termo mudar de significado no código, este arquivo muda no mesmo commit.

## Pessoas e papéis

| Termo | No código | Significado |
|---|---|---|
| **Apenado** | `Usuario` (tabela `usuario`) | Pessoa que cumpre pena ou medida alternativa. No código se chama "usuário", mas não faz login no painel: acessa apenas o Totem. |
| **Código do apenado** | `Usuario.codigo` | Código individual de cada apenado, informado no cadastro e trocado pelo da pena a cada pena nova. Pode ser igual ao de outro apenado: quem identifica a pessoa é o CPF. O backend não define um formato. |
| **Delegado / Administrador** | `Administrador` | Servidor do CPMA que opera o painel administrativo. Cadastra apenados e emite códigos de acesso. |
| **Nível de permissão** | `Administrador.nivelPermissao` | Inteiro enviado no JWT do administrador. A conta criada no primeiro acesso (`AuthService.primeiroAcesso`) tem nível `1`. O código não define outros níveis. |

## Pena e cumprimento

| Termo | No código | Significado |
|---|---|---|
| **Pena** | `Pena` | Pena ou medida alternativa de um apenado, com carga horária total e semanal. |
| **Tipo de pena** | `Pena.tipoPena` | Texto livre. O painel usa por padrão "Prestação de Serviços à Comunidade (PSC)". |
| **Código da pena** | `CodigoPenaCalculator` | Sequência por apenado: número do grupo + letra `a`–`z`. Exemplos: 1ª pena `1a`, 26ª `1z`, 27ª `2a`. |
| **Horas totais** | `Pena.horasTotais` | Carga horária que o apenado precisa cumprir. |
| **Horas semanais** | `Pena.horasSemanais` | Carga horária acordada por semana. |
| **Instituição principal** | `Pena.instituicaoPrincipal` (`fk_instituicao_id_instituicao`) | Instituição onde o apenado cumpre a pena, obrigatória. |
| **Instituições vinculadas** | `Pena.instituicoesVinculadas` (tabela `pena_instituicao`) | Instituições adicionais onde o apenado também pode cumprir horas. |
| **Registro de trabalho / frequência** | `RegistroDeTrabalho` | Um dia trabalhado, com os horários e os minutos cumpridos (`minutosCumpridos`). O servidor recusa dia futuro ou anterior à pena e horários que coincidam com outro registro do mesmo dia. |
| **Turno** | `horarioInicio`, `horarioAlmoco`, `horarioVolta`, `horarioSaida` | O dia tem até dois turnos: início → almoço e volta → saída. Os minutos do dia saem desses horários (`Jornada`), sem arredondamento. Não há turno noturno. |
| **LEP** | `CalculadoraExecucaoPenal` | Lei de Execução Penal. Referência de no máximo **8 h por dia** e no mínimo **7 h por semana**. Passar de 8 h no dia só gera aviso ao lançar a jornada; o mínimo semanal não é conferido. |
| **Término estimado** | `CalculadoraExecucaoPenal.calcularDataTerminoEstimada` | Data de início + `ceil(horasTotais × 7 / horasSemanais)` dias, em conta inteira, calculada pelo servidor quando o delegado não informa o término; o término informado prevalece. Faltas não mudam o término. |
| **Chave de idempotência** | `Pena.chaveIdempotencia` | Identifica um envio do cadastro de pena. Reenviar a mesma chave devolve a pena já criada, sem duplicar nem avançar o código do apenado. |

## Instituições

| Termo | No código | Significado |
|---|---|---|
| **Instituição parceira** | `Instituicao` | Entidade que recebe apenados para prestação de serviços. |
| **Tipo de instituição** | `TipoInstituicao` (tabela `"tipo_de_instituição"`; a entidade declara `tipoDeInstituição` e o Hibernate converte) | Categoria da instituição. |
| **Disponibilidade** | `DisponibilidadeInstituicao` | Horários em que a instituição recebe apenados, por dia da semana, com até dois turnos. |

## Totem e acesso do apenado

| Termo | No código | Significado |
|---|---|---|
| **Terminal Totem** | `cpma-desktop-totem` | Computador de autoatendimento, em modo kiosk, onde o apenado consulta o próprio prontuário. |
| **Chave do terminal** | header `X-Totem-Terminal-Key`, `cpma.totem.terminal-key` | Segredo que identifica um Totem autorizado perante a API. |
| **Whitelist de rede** | `cpma.totem.allowed-ips` | Endereços e faixas CIDR da LAN de onde as rotas `/totem` aceitam chamadas. |
| **Código de acesso** | `CodigoAcessoApenado` | Código numérico de **6 dígitos** que o Delegado gera para o apenado. Sem validade no pedido, vale 60 minutos; o painel pede 1440 (24 h). Gerar um novo cancela o anterior, e o painel pede confirmação antes. |
| **Status do código** | `CodigoAcessoApenado.status` | `ATIVO` (pode ser usado), `USADO` (já consumido), `CANCELADO` (substituído por um novo) ou `EXPIRADO` (só do sistema antigo: hoje o vencimento sai de `dataExpiracao`). |
| **2FA do Totem** | `/totem/etapa1/validar-codigo` e `/totem/etapa2/validar-biometria` | Acesso em duas etapas: primeiro o código, depois a verificação facial contra `Usuario.foto`. Só a etapa 2 emite o token de sessão. |
| **Token de sessão do apenado** | `TokenService.gerarTokenSessaoApenado` | JWT que dá acesso apenas aos dados do próprio apenado (regra em `AdminAuthFilter`). |
| **Foto de referência** | `Usuario.foto` | Foto do apenado em Base64, usada como referência na verificação facial. |
| **Log de acesso** | `LogAcessoApenado` | Auditoria de toda tentativa de acesso, com sucesso (`1`) ou falha (`0`). |
| **Método de acesso** | `LogAcessoApenado.metodo` | `2FA_ETAPA1_CODIGO`, `2FA_ETAPA2_CODIGO`, `2FA_ETAPA2_BIOMETRIA`, `2FA_ETAPA2_FALHA_TECNICA`, `RECONHECIMENTO_FACIAL`, `CODIGO_ACESSO`, `REDE_NAO_AUTORIZADA` ou `TERMINAL_NAO_AUTORIZADO`. |
