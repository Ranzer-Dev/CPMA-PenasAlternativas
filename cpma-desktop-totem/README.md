# LLMS.md — CPMA Desktop Totem (Terminal de Autoatendimento do Apenado)

> **Documentação Técnica para LLMs e Engenheiros de Software**  
> Este documento resume a arquitetura, regras de negócio, ciclo de vida do Sidecar Python e fluxo operacional do frontend `cpma-desktop-totem`. Permite entender o sistema sem iterar por múltiplos arquivos.

---

## 1. Identificação e Propósito
- **Nome do Projeto**: `cpma-desktop-totem`
- **Público-Alvo**: Apenados cumprindo penas e medidas alternativas em autoatendimento.
- **Finalidade**: Terminal físico Kiosk autônomo (tela cheia travada sem barras de SO) para que o apenado consulte seu saldo de cumprimento de pena (horas cumpridas, faltantes e percentual) e registre sua frequência através de validação biométrica facial em tempo real.
- **Importante**: Este módulo **NÃO** possui telas administrativas, cadastros ou tabelas de gestão (essas funções pertencem exclusivamente ao `cpma-desktop-delegado`).

---

## 2. Stack Tecnológico e Configuração
| Tecnologia | Versão / Tipo | Função |
| :--- | :--- | :--- |
| **Electron** | ^34.2.0 | Wrapper Kiosk desktop (`fullscreen: true`, `kiosk: true`, `autoHideMenuBar: true`) |
| **React** | ^18.3.1 | Framework de interface reativa |
| **TypeScript** | ^5.7.3 | Tipagem estática |
| **Vite** | ^6.1.0 | Bundler (Porta: `3001`, `base: './'`) |
| **Tailwind CSS** | ^4.0.6 | Framework visual com tema dark slate de alto contraste |
| **Lucide React** | ^0.475.0 | Ícones de interface |

- **Arquivo de entrada Vite**: `src-web/main.tsx` + `index.html`
- **Entrada Electron**: `electron/main.cjs`
- **Preload Electron**: `electron/preload.cjs`

---

## 3. Arquitetura do Sidecar Python (`cpma-facial-service`)
O Electron do Totem atua como gerenciador do microserviço Python local (`cpma-facial-service`), eliminando a necessidade de iniciar o Python manualmente:

1. **Inicialização Automática (`startPythonFacialService` em `main.cjs`)**:
   - No evento `app.whenReady()`, o Electron testa se a porta `8001` responde a `GET http://127.0.0.1:8001/health`.
   - Se estiver inativo, localiza a pasta `cpma-facial-service` (tanto em dev quanto nos `extraResources` da pasta instalada) e dispara:
     ```bash
     python app/main.py
     ```
     em modo oculto (`windowsHide: true`, sem abrir terminal preto).
2. **Encerramento Automático (`stopPythonFacialService` em `main.cjs`)**:
   - Ao fechar o Totem (`will-quit` ou `window-all-closed`), executa:
     ```bash
     taskkill /pid <PID> /f /t
     ```
     Isso garante que a webcam e a porta `8001` sejam liberadas sem processos órfãos.
3. **Área do Operador**: o botão de status (ou `Ctrl+Shift+C`) pede o PIN de 6 números, criado na primeira abertura. Dali se troca o servidor, sai do quiosque e fecha o totem. PIN esquecido e atalhos de desenvolvimento: veja `docs/ia/totem-e-acesso.md` na raiz do repositório.`docs/ia/totem-e-acesso.md`.

---

## 4. O Fluxo de 3 Etapas do Apenado (`TotemKioskView.tsx`)

Os estados e os tempos ficam em `src-web/fluxo/fluxoTotem.ts`. O totem só consulta: não registra presença nem horas.

```text
[ Etapa 1: código de 6 dígitos ]
          │ POST /api/v1/totem/etapa1/validar-codigo
          ▼
[ Etapa 2: foto ]
          │ POST /api/v1/totem/etapa2/validar-biometria (o backend compara com a foto cadastrada)
          ▼
[ Etapa 3: prontuário ]
          │
          └── 45 s, +30 s por toque até 90 s, ou "Finalizar Consulta" ──> [ volta à Etapa 1 ]
```

Nas etapas 1 e 2, 60 s sem toque também voltam ao início, para o código e o nome não ficarem na tela.

### Etapa 1: código de acesso
- Teclado numérico na tela (e o teclado físico): dígitos, "Limpar" e "Apagar". O sexto dígito envia sozinho.
- O código é o PIN de 6 dígitos que o delegado gerou na ficha do apenado. A resposta traz o nome do apenado, sem foto.

### Etapa 2: foto
- Com o `cpma-facial-service` local ativo, mostra o vídeo MJPEG de `http://127.0.0.1:8001/camera/stream` e captura por `/camera/capture`; sem ele, usa a webcam do navegador (`getUserMedia`).
- A foto vai ao backend, que chama `POST /compare` no serviço facial (limiar 0,6 nesta etapa) e confere a vivacidade. Rosto aceito gasta o código e devolve um token de sessão do apenado.

### Etapa 3: prontuário
- Dados do apenado e, para cada pena, as horas cumpridas e as que faltam, e os registros de trabalho.
- Ao encerrar, apaga os dados da tela e da memória antes da pessoa seguinte.

---

## 5. Serviços e APIs Integradas
- **`services/facialService.ts`** (serviço facial da própria máquina): `checkLocalSidecarHealth`, `getLocalMjpegStreamUrl`, `captureFromLocalSidecar`. O totem nunca chama `/compare`.
- **`services/totemApi.ts`** (backend, porta `8080`): etapas 1 e 2 levam o header `X-Totem-Terminal-Key`, configurado na área do operador (`Ctrl+Shift+C`); o prontuário usa o token de sessão do apenado.

---

## 6. Comandos e Scripts Úteis
```bash
# Desenvolvimento local web (porta 3001)
npm run dev

# Execução no Electron em modo Kiosk de desenvolvimento
npm run electron:dev

# Compilação estática do React/Vite (base relativa './')
npm run build

# Empacotar executável do Totem e instalador com Sidecar (.exe) na pasta release/
npm run electron:dist
```
