# CPMA - Sistema de Gestão de Penas Alternativas e Totem Biométrico

## 📋 Descrição

O **CPMA (Centro de Penas e Medidas Alternativas)** é um ecossistema distribuído para gestão, acompanhamento e validação biométrica de penas alternativas, instituições parceiras e registros de trabalho.

## 🏗️ Arquitetura do Sistema

O projeto é composto por 4 módulos principais e banco de dados **PostgreSQL**:

```
CPMA-PenasAlternativas/
├── cpma-backend/             # API REST central em Java 17 + Spring Boot 3 + JPA/Hibernate (PostgreSQL)
├── cpma-facial-service/      # Microserviço de Biometria Facial em Python (FastAPI + OpenCV + YuNet + FaceNet ONNX)
├── cpma-desktop-delegado/    # Painel Administrativo Desktop (Electron + React + TypeScript + Tailwind CSS)
├── cpma-desktop-totem/       # Terminal Kiosk de Autoatendimento do Apenado (Electron + React + Sidecar Biométrico)
├── contracts/                # Casos em JSON compartilhados pelos testes do backend, do serviço facial e dos apps
├── docs/                     # Log da refatoração (refatoracao-ub-mode.md) e glossário do domínio
├── scripts/                  # Scripts de inicialização e descoberta automática de rede LAN
├── docker-compose.yml        # Container oficial do PostgreSQL 16 (cpma-postgres)
├── start_admin.bat           # Inicializador completo do PC do Delegado (Servidor + Painel)
├── start_totem.bat           # Inicializador do Terminal Totem Kiosk
└── test_all.bat              # Suíte completa de testes automatizados e validação de builds
```

## 🏛️ Arquitetura de Software (Modelo C4)

A arquitetura está descrita nos quatro níveis do **Modelo C4**, do contexto até o esquema de dados. Os diagramas abaixo são renderizados pelo GitHub (Mermaid).

### Nível 1: Contexto do Sistema

O CPMA atende dois perfis: o **Delegado/servidor do CPMA**, que cadastra apenados, penas, instituições e frequência, e o **apenado**, que consulta o próprio prontuário no terminal Totem após se identificar por código e biometria facial.

```mermaid
flowchart TB
    Delegado["Delegado / Servidor do CPMA<br><i>Cadastra apenados, penas, instituições<br>e registros de trabalho; emite códigos de acesso</i>"]
    Apenado["Apenado<br><i>Cumpre prestação de serviços à comunidade<br>e consulta seu prontuário no Totem</i>"]

    CPMA["Sistema CPMA<br><b>Gestão de Penas Alternativas e Totem Biométrico</b><br><i>Controla penas, carga horária e frequência,<br>valida identidade por código + face e audita acessos</i>"]

    Camera["Webcams<br><i>Câmera do PC do Delegado e do Totem</i>"]
    Impressora["Impressora<br><i>Relatórios e prontuários</i>"]

    Delegado -->|"Opera o painel administrativo"| CPMA
    Apenado -->|"Digita o código de 6 dígitos e apresenta o rosto"| CPMA
    Camera -->|"Fornece imagens para cadastro e verificação facial"| CPMA
    CPMA -->|"Imprime relatórios oficiais"| Impressora
```

### Nível 2: Contêineres

Tudo roda em **um único PC**: banco, API, serviço biométrico, painel e totem. O PostgreSQL (`5432`), a API (`8080`) e o serviço facial (`8001`) escutam só em `127.0.0.1`, sem porta aberta na rede. Para separar o totem em outra máquina, veja `docs/ia/seguranca.md`.

```mermaid
flowchart TB
    Delegado["Delegado"]
    Apenado["Apenado"]

    subgraph PCDelegado["PC do Delegado (servidor)"]
        Painel["cpma-desktop-delegado<br><b>Electron 34 + React 18 + TypeScript</b><br><i>Painel administrativo</i>"]
        API["cpma-backend<br><b>Java 17 + Spring Boot 3.3</b><br><i>API REST em 127.0.0.1:8080/api/v1</i>"]
        Facial["cpma-facial-service<br><b>Python + FastAPI</b><br><i>Comparação facial em 127.0.0.1:8001<br>(OpenCV, YuNet, FaceNet ONNX)</i>"]
        DB[("PostgreSQL 16<br><b>Docker: cpma-postgres</b><br><i>127.0.0.1:5432, banco cpma</i>")]
    end

    subgraph Totem["Terminal Totem"]
        Kiosk["cpma-desktop-totem<br><b>Electron 34 + React 18 (modo kiosk)</b><br><i>Autoatendimento do apenado</i>"]
        Sidecar["cpma-facial-service (sidecar)<br><b>Python + FastAPI</b><br><i>Stream e captura da câmera em 127.0.0.1:8001</i>"]
    end

    Delegado --> Painel
    Apenado --> Kiosk

    Painel -->|"HTTP/JSON + Bearer JWT"| API
    Kiosk -->|"HTTP/JSON local<br>X-Totem-Terminal-Key + JWT"| API
    Kiosk -->|"Inicia o processo e lê<br>/camera/stream e /camera/capture"| Sidecar
    API -->|"POST /compare"| Facial
    API -->|"JDBC (Spring Data JPA / Hibernate)"| DB
```

### Nível 3: Componentes do `cpma-backend`

A API segue três camadas: **controllers** REST, **services** com as regras de negócio e **repositories** Spring Data JPA. Dois filtros de segurança protegem as rotas antes que cheguem aos controllers. As decisões deles ficam em classes puras, testadas sem servidor: `IpWhitelist` decide quais IPs da LAN podem chamar o Totem e `PoliticaAcessoApenado` decide quais rotas o token do apenado pode abrir. Os dados de entrada são validados nos DTOs: o CPF usa `@CpfValido`, que confere os dígitos verificadores.

```mermaid
flowchart TB
    Clientes["Painel do Delegado / Totem"]

    subgraph Seguranca["api.security"]
        TotemFilter["TotemSecurityFilter<br><i>Rotas /totem: whitelist de IPs da LAN<br>e header X-Totem-Terminal-Key</i>"]
        AdminFilter["AdminAuthFilter<br><i>Valida o JWT do administrador<br>e do apenado</i>"]
        IpW["IpWhitelist<br><i>IPs e faixas CIDR liberados</i>"]
        Politica["PoliticaAcessoApenado<br><i>Rotas que o token do apenado<br>pode abrir (só os próprios dados)</i>"]
    end

    subgraph Controllers["api.controller"]
        AuthC["AuthController<br>/auth"]
        UsuarioC["UsuarioController<br>/usuarios"]
        PenaC["PenaController<br>/penas"]
        RegistroC["RegistroTrabalhoController<br>/registros-trabalho"]
        InstC["InstituicaoController<br>/instituicoes"]
        TotemC["TotemController<br>/totem"]
        AudC["AuditoriaController<br>/auditoria"]
    end

    Erros["GlobalExceptionHandler<br><i>Padroniza erros (StandardApiError)</i>"]

    subgraph Services["domain.service"]
        AuthS["AuthService"]
        TokenS["TokenService<br><i>JWT (jjwt)</i>"]
        UsuarioS["UsuarioService"]
        PenaS["PenaService"]
        RegistroS["RegistroTrabalhoService"]
        InstS["InstituicaoService"]
        TotemS["TotemService<br><i>Código temporário + 2FA facial</i>"]
        AudS["AuditoriaService"]
        BioS["BiometriaClientService<br><i>Cliente HTTP do serviço facial</i>"]
    end

    subgraph Util["domain.util"]
        Calc["CalculadoraExecucaoPenal<br><i>Horas, estimativa do término e pena cumprida</i>"]
        CodPena["CodigoPenaCalculator"]
        Hasher["PasswordHasher<br><i>SHA-256</i>"]
        CpfU["Cpf<br><i>Dígitos verificadores</i>"]
    end

    Repos["domain.repository<br><i>9 repositórios Spring Data JPA</i>"]
    DB[("PostgreSQL")]
    Facial["cpma-facial-service"]

    Clientes --> TotemFilter --> AdminFilter --> Controllers
    TotemFilter --> IpW
    AdminFilter --> Politica
    Controllers -.->|"exceções"| Erros

    AuthC --> AuthS
    UsuarioC --> UsuarioS
    PenaC --> PenaS
    PenaC --> RegistroS
    RegistroC --> RegistroS
    InstC --> InstS
    TotemC --> TotemS
    AudC --> AudS

    AuthS --> Hasher
    AuthS --> TokenS
    AdminFilter --> TokenS
    TotemS --> TokenS
    TotemS --> BioS
    PenaS --> Calc
    PenaS --> CodPena
    RegistroS --> Calc

    Services --> Repos --> DB
    BioS -->|"POST /compare"| Facial
```

#### Fluxo dinâmico: acesso do apenado no Totem

O acesso ao prontuário exige dois fatores: o código temporário emitido pelo Delegado e a verificação facial contra a foto cadastrada do apenado. Todas as tentativas são registradas em `LogAcessoApenado`.

```mermaid
sequenceDiagram
    actor D as Delegado
    participant P as cpma-desktop-delegado
    actor A as Apenado
    participant T as cpma-desktop-totem
    participant S as Sidecar facial (Totem)
    participant API as cpma-backend
    participant F as cpma-facial-service
    participant DB as PostgreSQL

    D->>P: Gera código de acesso do apenado
    P->>API: POST /totem/codigo-temporario
    API->>DB: Salva CodigoAcessoApenado
    API-->>P: Código de 6 dígitos com validade

    A->>T: Digita o código
    T->>API: POST /totem/etapa1/validar-codigo
    API->>DB: Confere código e validade, grava log
    API-->>T: Etapa 1 aprovada

    T->>S: GET /camera/capture
    S-->>T: Foto do rosto
    T->>API: POST /totem/etapa2/validar-biometria
    API->>F: POST /compare (foto capturada x foto cadastrada)
    F-->>API: match + confiança
    API->>DB: Marca código como USADO e grava log
    API-->>T: JWT de sessão do apenado

    T->>API: GET /usuarios/{id}, /penas/usuario/{id}, /penas/{id}/resumo, /registros-trabalho/pena/{id}
    API-->>T: Prontuário, horas cumpridas e frequência
```

### Nível 4: Modelo de Dados

As entidades JPA do pacote `domain.entity` mapeiam uma a uma as tabelas do PostgreSQL. O esquema é criado e atualizado pelo Flyway, com as migrações de `cpma-backend/src/main/resources/db/migration`, aplicadas quando o backend sobe. A foto do apenado, usada como referência biométrica, fica em `Usuario.foto` (Base64). A tabela de tipos se chama `"tipo_de_instituição"` no banco (com aspas, por causa do acento); a entidade declara `tipoDeInstituição` e o Hibernate converte o nome.

```mermaid
erDiagram
    ADMINISTRADOR ||--o{ USUARIO : "cadastra"
    ADMINISTRADOR ||--o{ CODIGO_ACESSO_APENADO : "emite"
    USUARIO ||--o{ PENA : "cumpre"
    USUARIO ||--o{ CODIGO_ACESSO_APENADO : "recebe"
    USUARIO |o--o{ LOG_ACESSO_APENADO : "gera"
    CODIGO_ACESSO_APENADO |o--o{ LOG_ACESSO_APENADO : "auditado em"
    TIPO_INSTITUICAO ||--o{ INSTITUICAO : "categoriza"
    INSTITUICAO ||--o{ DISPONIBILIDADE_INSTITUICAO : "oferece turnos"
    INSTITUICAO ||--o{ PENA : "instituição principal"
    PENA ||--o{ PENA_INSTITUICAO : "vincula"
    INSTITUICAO ||--o{ PENA_INSTITUICAO : "vinculada"
    PENA ||--o{ REGISTRO_DE_TRABALHO : "contabiliza"
    INSTITUICAO |o--o{ REGISTRO_DE_TRABALHO : "local"

    ADMINISTRADOR {
        bigint id_admin PK
        varchar nome
        varchar cpf UK
        varchar senha "hash SHA-256"
        int nivel_permissao
        varchar pergunta_secreta
        varchar resposta_secreta
        timestamptz criado_em
    }

    USUARIO {
        bigint id_usuario PK
        varchar codigo
        varchar nome
        varchar cpf UK
        date data_nascimento
        varchar endereco
        varchar bairro
        varchar cidade
        varchar cep
        varchar uf
        varchar nacionalidade
        text foto "Base64, referência biométrica"
        text observacao
        varchar telefone
        bigint fk_administrador_id_admin FK
        timestamptz criado_em
    }

    PENA {
        bigint id_pena PK
        varchar tipo_pena
        date data_inicio
        date data_termino
        text descricao
        varchar dias_semana_e_horarios_disponivel
        text atividades_acordadas
        int horas_semanais
        float8 tempo_pena
        uuid chave_idempotencia UK
        int horas_totais
        bigint fk_usuario_id_usuario FK
        bigint fk_instituicao_id_instituicao FK
        timestamptz criado_em
    }

    PENA_INSTITUICAO {
        bigint fk_pena_id_pena FK
        bigint fk_instituicao_id_instituicao FK
    }

    TIPO_INSTITUICAO {
        bigint id_tipo PK
        varchar tipo
        timestamptz criado_em
    }

    INSTITUICAO {
        bigint id_instituicao PK
        varchar nome
        varchar endereco
        varchar bairro
        varchar cidade
        varchar cep
        varchar uf
        varchar responsavel
        varchar telefone
        bigint tipo FK
        timestamptz criado_em
    }

    DISPONIBILIDADE_INSTITUICAO {
        bigint id_disponibilidade PK
        varchar dia_semana
        varchar hora_inicio_1
        varchar hora_fim_1
        varchar hora_inicio_2
        varchar hora_fim_2
        bigint fk_instituicao_id_instituicao FK
        timestamptz criado_em
    }

    REGISTRO_DE_TRABALHO {
        bigint id_registro PK
        date data_trabalho
        int minutos_cumpridos
        varchar atividades
        time horario_inicio
        time horario_almoco
        time horario_volta
        time horario_saida
        bigint fk_pena_id_pena FK
        bigint fk_instituicao_id_instituicao FK
        timestamptz criado_em
    }

    CODIGO_ACESSO_APENADO {
        bigint id_codigo_acesso PK
        bigint fk_usuario_id_usuario FK
        bigint fk_admin_id_admin FK
        varchar codigo
        timestamptz data_geracao
        timestamptz data_expiracao
        timestamptz data_uso
        varchar status
    }

    LOG_ACESSO_APENADO {
        bigint id_log PK
        bigint fk_usuario_id_usuario FK
        bigint fk_codigo_acesso_id FK
        varchar metodo
        int sucesso
        varchar codigo_tentado
        text mensagem
        timestamptz data_hora
    }
```

#### Datas, horários e horas cumpridas

| Dado | Tipo | Regra |
|---|---|---|
| Dia (trabalho, início e término da pena, nascimento) | `DATE` / `LocalDate` | Sem fuso. O "hoje" segue `cpma.fuso-horario` (padrão `America/Sao_Paulo`). |
| Horários da jornada | `TIME` / `LocalTime` | Hora do relógio, sem fuso. Não há turno que passe da meia-noite. |
| Tempo cumprido | `INTEGER minutos_cumpridos` | Calculado pelo servidor a partir dos horários, sem arredondar. As horas decimais da API são só para leitura. |
| Eventos (criação, código do Totem, auditoria) | `TIMESTAMPTZ` / `Instant` | A API devolve em UTC (`Z`) e a tela converte para a hora local. |

A migração V2 converte os dados antigos. O que não pôde ser convertido, ou cujas horas não batem com os horários, fica listado em `migracao_datas_revisao` com o total anterior mantido. Faça um backup (`pg_dump`) antes de subir esta versão sobre um banco com dados.

#### Reenvio do cadastro de pena

O painel envia `chaveIdempotencia` (UUID) em `POST /penas`. Se a resposta se perder e o delegado salvar de novo, o servidor reconhece a chave e devolve a pena já criada. A mesma chave com dados diferentes é recusada com `409 PENA_JA_CADASTRADA`. Sem a chave, cada pedido cria uma pena.

A data de término é estimada pelo servidor (`POST /penas/estimativa`), e o delegado pode mudá-la: o término informado prevalece. Se a estimativa não responder, o painel deixa o campo vazio e o servidor calcula a data ao salvar.

## 🛠️ Tecnologias Utilizadas

- **Banco de Dados**: PostgreSQL 16 (exclusivo)
- **Backend (`cpma-backend`)**: Java 17, Spring Boot 3.3.4, Spring Data JPA, PostgreSQL JDBC, JWT (`jjwt`)
- **Serviço Biométrico (`cpma-facial-service`)**: Python 3.10+, FastAPI, Uvicorn, OpenCV, ONNX Runtime (YuNet + FaceNet)
- **Aplicações Desktop (`cpma-desktop-delegado` e `cpma-desktop-totem`)**: Electron 34, React 18, TypeScript, Vite 6, Tailwind CSS 4

## 🚀 Como Executar

### 1. Banco de Dados PostgreSQL

Inicie o PostgreSQL localmente na porta `5432` (banco `cpma`) ou via Docker:

```bash
docker compose up -d
```

Variáveis de ambiente do `cpma-backend` (os padrões ficam em `cpma-backend/src/main/resources/application.properties`; não copie valores de senha ou chave para documentos):

| Variável | Propriedade | Para que serve |
|---|---|---|
| `CPMA_DB_URL` | `spring.datasource.url` | Banco do sistema. O padrão é o PostgreSQL local na porta 5432, e subir o backend aplica as migrações nele. |
| `CPMA_DB_USER`, `CPMA_DB_PASS` | `spring.datasource.username`, `spring.datasource.password` | Usuário e senha do banco. Troque os do `docker-compose.yml` em instalação real. |
| `CPMA_JWT_SECRET` | `cpma.security.jwt.secret` | Segredo que assina os tokens. Sem ele, o servidor sorteia um a cada início e as sessões abertas caem. |
| `CPMA_TOTEM_TERMINAL_KEY` | `cpma.totem.terminal-key` | Chave que o totem envia em `X-Totem-Terminal-Key`. Defina uma própria; o totem usa a mesma em `CPMA_TERMINAL_KEY`. |
| `CPMA_TOTEM_ALLOWED_IPS` | `cpma.totem.allowed-ips` | IPs de onde o totem pode chamar as etapas. |
| `CPMA_PAINEL_ALLOWED_IPS` | `cpma.painel.allowed-ips` | IPs de onde o painel pode entrar como administrador. |
| `CPMA_SERVER_ADDRESS` | `server.address` | Endereço em que a API escuta. O padrão `127.0.0.1` vale para o PC único. |
| `CPMA_LOG_FILE` | `logging.file.name` | Arquivo de log do backend. |

Do totem (`cpma-desktop-totem/electron/main.cjs`): `CPMA_SERVER_IP`, `CPMA_SERVER_PORT`, `CPMA_API_URL`, `CPMA_TERMINAL_ID`, `CPMA_TERMINAL_KEY`, `CPMA_KIOSK`. Do painel: `CPMA_API_URL`. Servidor e totem em máquinas diferentes: veja `docs/ia/seguranca.md` (sem criptografia na rede, use só rede exclusiva).

### 2. Iniciar o PC do Delegado (Servidor + Painel Administrativo)

```bat
.\start_admin.bat
```
Ou via npm:
```bash
npm run start:admin
```

Na primeira vez, o painel pede para criar a conta do administrador.

### 3. Iniciar o Terminal Totem (Autoatendimento do Apenado)

```bat
.\start_totem.bat
```
Ou via npm:
```bash
npm run start:totem
```

## 🧪 Testes e Validação de Build

Para rodar a bateria completa de testes (`cpma-backend`, `cpma-facial-service`, os testes Vitest de `cpma-desktop-delegado` e `cpma-desktop-totem`) e validar os builds dos dois apps:

Os testes criam, alteram e apagam dados, por isso usam um PostgreSQL descartável, nunca o banco do sistema. A porta `5432` é recusada.

```bat
docker run -d --rm --name cpma-test -p 127.0.0.1:55432:5432 -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=cpma postgres:16-alpine
set CPMA_TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/cpma
.\test_all.bat
docker stop cpma-test
```

Cada módulo também roda isolado:

| Módulo | Comando |
|---|---|
| `cpma-backend` | `mvn -f cpma-backend/pom.xml test` (sem `CPMA_TEST_DB_URL`, os testes de integração são pulados) |
| `cpma-facial-service` | `python -m pytest -q`, dentro de `cpma-facial-service` |
| `cpma-desktop-delegado` / `cpma-desktop-totem` | `npm test` (Vitest); `npm run coverage` para a cobertura |

As regras que mais de um módulo implementa são conferidas contra os mesmos casos em `contracts/`:

| Arquivo | O que fixa | Quem testa contra ele |
|---|---|---|
| `horas-turnos.json` | Horas de um dia de trabalho (soma dos turnos, 2 casas) | backend e Delegado |
| `cpf-casos.json` | CPFs válidos e inválidos | backend e Delegado |
| `facial-compare.json` | Pedido e resposta de `POST /compare` | backend e serviço facial |
| `prontuario-apenado.json` | Campos que o Totem lê do prontuário | backend e Totem |
