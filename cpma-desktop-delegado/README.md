# LLMS.md — CPMA Desktop Delegado (Mesa do Delegado)

> **Documentação Técnica para LLMs e Engenheiros de Software**  
> Este documento resume a arquitetura, regras de negócio, componentes e fluxo de dados do frontend `cpma-desktop-delegado`. Ele permite entender o sistema sem iterar por múltiplos arquivos.

---

## 1. Identificação e Propósito
- **Nome do Projeto**: `cpma-desktop-delegado`
- **Público-Alvo**: Delegado de Polícia, Assistentes Sociais e Administradores da Central de Penas e Medidas Alternativas (CPMA).
- **Finalidade**: Sistema administrativo (desktop) para gestão integral de apenados que cumprem penas e medidas alternativas, controle de horas, cadastro de instituições parceiras conveniadas e emissão de códigos PIN para autoatendimento no Totem.
- **Importante**: Este módulo **NÃO** contém telas de autoatendimento nem biometria facial interativa de totem (essas funções pertencem exclusivamente ao `cpma-desktop-totem`).

---

## 2. Stack Tecnológico e Configuração
| Tecnologia | Versão / Tipo | Função |
| :--- | :--- | :--- |
| **Electron** | ^34.2.0 | Wrapper desktop nativo para Windows (Janela 1280x850, redimensionável) |
| **React** | ^18.3.1 | Biblioteca de interface e estado |
| **TypeScript** | ^5.7.3 | Tipagem estática |
| **Vite** | ^6.1.0 | Bundler e servidor de desenvolvimento (Porta: `3000`, `base: './'`) |
| **Tailwind CSS** | ^4.0.6 | Framework de estilos e design system |
| **Lucide React** | ^0.475.0 | Conjunto de ícones vetoriais modernos |

- **Arquivo de entrada Vite**: `src-web/main.tsx` + `index.html`
- **Entrada Electron**: `electron/main.cjs`
- **Preload Electron**: `electron/preload.cjs`

---

## 3. Arquitetura da Interface (Padrão SaaS)
O aplicativo adota layout estilo SaaS moderno composto por:
1. **`Sidebar.tsx` (Menu Lateral Retrátil)**:
   - **Topo**: Brasão do Estado de São Paulo (`/images/logoSP.png`), sigla CPMA e badge "SaaS".
   - **VISÃO GERAL**: `dashboard` (Painel Geral).
   - **EXECUÇÃO PENAL**: `usuarios` (Apenados), `penas` (Penas Alternativas), `instituicoes` (Instituições), `pontos` (Frequência / Ponto), `facial` (Biometria Facial: identifica o apenado por uma foto, com `POST /totem/reconhecer`).
   - **AUDITORIA & CONFORMIDADE**: `auditoria` (Trilha de Auditoria).
   - **Rodapé**: Cartão do delegado logado com avatar, indicador de status "Sessão Ativa" e botão de encerramento de sessão (`logout`).
2. **`HeaderSaaS.tsx` (Topbar de Produtividade)**:
   - **Breadcrumbs**: Hierarquia da navegação ativa (`CPMA > [Módulo] > [Subitem]`).
   - **Busca Rápida Global**: Input com atalho para localizar apenado por CPF ou nome em tempo real.
   - **Badge de Conexão**: Status do banco de dados (ex: `PostgreSQL Ativo`).
   - **Atalho de Ação**: Botão `+ Novo Apenado` para criação direta de prontuário.
3. **`App.tsx` (Shell Orquestrador)**:
   - Gerencia a máquina de estados da visão ativa (`viewAtual`), sessão de autenticação (`adminLogado`) e parâmetros de navegação entre prontuários.

---

## 4. Mapa de Componentes e Funcionalidades

### `LoginView.tsx` (Autenticação Institucional)
- **Visual**: Fundo claro com o brasão oficial do Governo do Estado de São Paulo e Secretaria da Administração Penitenciária.
- **Campos**: CPF (com máscara automática `000.000.000-00`) e Senha de acesso com botão de visualização (Eye/EyeOff).
- **Navegação**: `SenhaView.tsx` cuida do primeiro acesso (banco sem administrador), da troca e da redefinição de senha.

### `DashboardView.tsx` (Painel Geral)
- **Painéis de Controle (KPIs Solicitados)**:
  1. `Apenados Cadastrados`: Contador com status "Ativos no Sistema".
  2. `Processos / Penas`: Total de processos com status "Em Cumprimento".
  3. `Instituições Parceiras`: Total de instituições com status "Conveniadas".
- **Busca Rápida de Apenado**:
  - Busca por nome, CPF (com/sem pontuação) ou código da pena.
  - Exibe lista suspensa de resultados com avatar, nome, CPF formatado e código do processo.
  - Ao clicar no resultado, dispara `onSelecionarApenado(u)` abrindo o `DetalheApenadoView`.

### `DetalheApenadoView.tsx` (Ficha do Apenado)
- **Cabeçalho**: foto, CPF, data de nascimento, telefone, endereço e observação.
- **Resumo da pena**: horas da pena, minutos cumpridos, saldo e barra de progresso; pena cumprida aparece como "Concluída" e não recebe mais jornada.
- **Registros de trabalho**: jornadas lançadas, com exclusão (que pede confirmação).
- **PIN do Totem**: "Gerar PIN Totem (24h)" pede confirmação e chama `POST /totem/codigo-temporario` com validade de 1440 minutos; o PIN anterior do apenado deixa de valer.

### `CadastroUsuarioView.tsx` (Formulário do Apenado)
- Cadastro e edição de apenados, com conferência do CPF (`limparCPF`, `validarCPF`).
- Foto pela webcam ou por arquivo; o servidor confere se há um rosto.
- A edição envia a versão que abriu: se o apenado foi alterado depois, o servidor recusa e a tela mostra o motivo.

### `CadastroPenaView.tsx`
- Tipo de pena, instituição principal e outras, início, horas semanais e totais, término estimado pelo servidor (editável) e um campo livre "Descrição / Processo".

### `CadastroInstituicaoView.tsx`
- Cadastro de instituições parceiras, com tipo e dias e horários de disponibilidade.

### `CadastroRegistroDeTrabalhoView.tsx`
- Folha de ponto: uma linha por jornada (entrada, almoço, volta e saída). "Adicionar Mês" monta as segundas e quartas do mês. Não há abono, atraso nem atestado.

### `IdentificacaoFacialView.tsx`
- Identifica o apenado por uma foto tirada na hora.

### `AuditoriaView.tsx`
- Tentativas de acesso no totem e ações dos administradores (cadastros, edições, exclusões e PINs gerados).

---

## 5. Comunicação com o Backend
- Toda chamada passa por `src-web/services/api.ts`, com o token do administrador. Não há dados de reserva em memória: sem o servidor, a tela mostra o erro.
- Rotas e formatos: `docs/ia/api.md` e `docs/ia/delegado.md` na raiz do repositório.

---

## 6. Comandos e Scripts Úteis
```bash
# Desenvolvimento local web (porta 3000)
npm run dev

# Execução no Electron (janela desktop de desenvolvimento)
npm run electron:dev

# Compilação estática do React/Vite
npm run build

# Empacotar executável portátil e instalador NSIS (.exe) na pasta release/
npm run electron:dist
```
