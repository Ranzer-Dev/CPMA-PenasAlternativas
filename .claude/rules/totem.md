---
paths:
  - "cpma-desktop-totem/**"
---

# Regras do totem (Electron, React, sidecar facial local)

Detalhes: [totem-e-acesso](../../docs/ia/totem-e-acesso.md), [biometria](../../docs/ia/biometria.md), [seguranca](../../docs/ia/seguranca.md), [testes](../../docs/ia/testes.md).

- Codigo web em `cpma-desktop-totem/src-web/`; Electron em `cpma-desktop-totem/electron/`. Dev na porta 3001.
- O totem so chama o backend por `cpma-desktop-totem/src-web/services/totemApi.ts` e o servico facial local (`127.0.0.1:8001`) por `cpma-desktop-totem/src-web/services/facialService.ts`. Quem chama `/compare` e o backend, nunca o totem.
- Fluxo: etapa 1 (codigo de 6 digitos), etapa 2 (foto), prontuario com token `APENADO_SESSION`. Estados e tempos em `cpma-desktop-totem/src-web/fluxo/fluxoTotem.ts`.
- As rotas de etapa levam IP liberado e `X-Totem-Terminal-Key`. Endereco do servidor e chave se configuram em `cpma-desktop-totem/src-web/components/ConfigServidorModal.tsx`.
- O token de sessao do apenado vale 5 minutos (`TokenService`, B17) e so serve para GET do proprio prontuario.
- Os campos do prontuario seguem `contracts/prontuario-apenado.json`; mude o contrato e o backend junto (`ProntuarioContratoTest`).
- A foto de captura vai em base64 puro; foto com `data:image/...;base64,` tambem e aceita pelo servico facial.
- Camera: `cpma-desktop-totem/src-web/hooks/useCamera.ts` usa o MJPEG do sidecar quando ele responde e cai na webcam do navegador.
- Sair do quiosque, fechar e mudar a configuracao exigem o PIN do operador, conferido em `cpma-desktop-totem/electron/operador.cjs`. Handler novo desse tipo em `main.cjs` precisa checar `operador.liberado()`. A tela tem de funcionar sem teclado fisico.
- E um terminal publico: dado pessoal nao pode sobrar na tela nem na memoria para a pessoa seguinte.
- Prova: `npx tsc --noEmit`, `npx vitest run` e `npx vite build` em `cpma-desktop-totem`.
