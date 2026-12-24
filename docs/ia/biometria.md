---
assunto: caminho da foto do cadastro a comparacao facial, servico facial (rotas, modelos, limiar, vivacidade, modo reserva), contrato com o backend e reconhecimento um para muitos
leia-quando: vai mexer em foto do apenado, na comparacao 1:1 do Totem, no reconhecimento 1:N do painel, no cpma-facial-service ou no contrato /compare
fontes:
  - cpma-facial-service/app/main.py
  - cpma-facial-service/app/biometrics.py
  - cpma-facial-service/app/regras.py
  - cpma-facial-service/app/schemas.py
  - cpma-facial-service/app/camera.py
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/service/BiometriaClientService.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/service/TotemService.java
  - contracts/facial-compare.json
  - cpma-desktop-delegado/src-web/components/IdentificacaoFacialView.tsx
---

# Biometria facial

A foto e cadastrada no painel e guardada como texto em `Usuario.foto`. O Totem captura outra foto e o backend pede ao servico facial (Python, porta 8001) que compare as duas. O backend decide o acesso; o servico so devolve semelhanca. Fluxo de telas e codigo de acesso: [totem-e-acesso](totem-e-acesso.md). O delegado remove a foto pelo botao "Remover" do cadastro; o apenado sem foto sai da identificacao 1:N e e recusado na etapa 1 do totem (`USER_PHOTO_NOT_REGISTERED`). Por quanto tempo guardar a foto depois da pena e decisao em aberto (B20).

## Regras

- Contrato de `POST /compare` entre `BiometriaClientService` e o servico: `contracts/facial-compare.json` (nao copie o conteudo). O backend envia `imageA` (captura ao vivo), `imageB` (foto cadastrada) e `threshold`; le so `match` e `confidence`. Os campos `isLive` e `spoofReason` chegam e sao ignorados.
- `imageA` e sempre a captura; `imageB` e sempre a foto cadastrada. `BiometricEngine.comparar` so avalia vivacidade de A.
- Vivacidade reprovada, sem rosto em A ou sem rosto em B: `match = false` e `confidence = 0`. Para o backend isso e um rosto que nao confere (`BIOMETRIA_MISMATCH`); o motivo do spoof nao aparece para o apenado.
- Limiar: `CompareFacesRequest.threshold` aceita de 0 (exclusivo) a 1; fora disso o servico responde 422. Sem limiar vale 0.65. Quem decide o limiar de cada fluxo:
  - etapa 2 do Totem: `TotemService.LIMIAR_TOTEM` (0.6);
  - reconhecimento 1:N: `TotemService.LIMIAR_IDENTIFICACAO` (0.7). As telas nao enviam limiar, e o servidor ignora o campo se vier.
- Pontuacao: cosseno entre embeddings FaceNet normalizados, preso a [0, 1], 4 casas. Confere quando `pontuacao >= threshold`.
- Cada limite numerico da deteccao e da vivacidade mora em `cpma-facial-service/app/regras.py` (funcoes puras, sem camera nem modelos). Mudou um limite: mude ali e em `cpma-facial-service/tests/test_regras.py`.
- Foto aceita como base64 puro ou data URI (`bytes_do_base64`). O servico nunca grava imagem.
- O servico e local por desenho: escuta em `127.0.0.1`, sem autenticacao, e o backend o chama por `cpma.facial.service.url`. No Totem ele tambem roda no proprio terminal (ver [totem-e-acesso](totem-e-acesso.md)).

## Fluxo

Cadastro da foto (`cpma-desktop-delegado/src-web/components/CadastroUsuarioView.tsx`):
1. Webcam (`getUserMedia`) ou arquivo; a captura vira JPEG 400x400 (qualidade 0,85) em data URI.
2. `payloadDoUsuario` envia `foto` (omitida se vazia) em `POST/PUT /usuarios`.
3. `UsuarioService.cadastrar` grava `foto`; `atualizar` so troca se vier nao vazia, entao a foto antiga fica quando o campo e omitido.
4. O backend nao valida se ha rosto na foto: isso so aparece na etapa 2.

Comparacao 1:1 (etapa 2 do Totem):
1. `useCamera.capturar`: servico local (`GET /camera/capture`, `rawBase64`, ultimo quadro limpo) ou quadro do video em JPEG 0,9.
2. `POST /totem/etapa2/validar-biometria` -> `TotemService.validarBiometriaEtapa2` -> `BiometriaClientService.compararFaces`.
3. Prazos do backend: conexao 3 s, resposta 10 s. 400 (imagem ilegivel): `BIOMETRIC_PHOTO_INVALID` (422, `BiometriaClientService.FOTO_ILEGIVEL`). 503 (sem modelo), falha de rede ou JSON ilegivel: `BIOMETRIC_SERVICE_UNAVAILABLE` (503). Outro status diferente de 200: `BIOMETRIC_SERVICE_ERROR` (502). Resposta sem `match`/`confidence` vale como nao confere. Thread interrompida durante a chamada tambem da 503, e o aviso de interrupcao e devolvido a ela (B68).

Servico facial (`cpma-facial-service/app/main.py`):
- `GET /health`; `GET /camera/stream` (MJPEG com rostos marcados); `GET /camera/capture` (foto, `faceDetected`, `isLive`, `spoofReason`; reaproveita o quadro do video so se tiver ate 1 s, e o descarta ao soltar a camera ou quando a leitura falha, para nao entregar a pessoa anterior); `POST /verificar-rosto` (`{image}` -> `{rostos}`; 400 imagem ilegivel, 503 sem detector), que o backend chama para conferir a foto do cadastro (`BiometriaClientService.verificarRosto`, `FotoDoApenado`, B46); `POST /compare`. `POST /detect`, `POST /camera/release` e o parametro `camera_index` sairam por falta de chamador (B97; `test_rotas_sem_chamador_sairam`): o video e sempre a webcam 0.
- Erros: imagem ilegivel 400; corpo incompleto 422; falha inesperada 500; sem webcam em `/camera/capture` 500.
- Imagem recebida (B80, `decode_image_from_bytes`): vazia, acima de 15 MiB, de formato que nao seja JPEG, PNG, WebP ou BMP, ou acima de 40 Mpx e 400, antes de decodificar. As dimensoes saem do cabecalho (`regras.dimensoes_da_imagem`), porque um PNG de 1 MiB pode descomprimir em 1 GB; o `OPENCV_IO_MAX_IMAGE_PIXELS` de `cpma-facial-service/app/__init__.py` so vale se definido antes do primeiro uso do OpenCV, entao e so a segunda trava. A imagem aceita e reduzida para 1280 px no lado maior. Sem rosto, `analisar` e `comparar` dizem `isLive: false` com `spoofReason: SEM_ROSTO` (antes, vivo e sem motivo). Testes: `cpma-facial-service/tests/test_imagem.py`.
- Camera reservada ao totem (B79): `/camera/*` exige o cabecalho `X-CPMA-Camera` com o segredo que o servico sorteia ao subir e grava, com permissao 600, em `CPMA_FACIAL_SEGREDO_ARQUIVO` ou `cpma-segredo-camera.txt` na pasta temporaria do usuario (`cpma-facial-service/app/segredo.py`); sem ele, 403. Quem o poe e o processo principal do Electron do totem (`porSegredoDaCamera` em `cpma-desktop-totem/electron/main.cjs`), lendo o arquivo a cada pedido; a tela nao o ve. O CORS libera so `null` (o `file://` do Electron) e o Vite do totem (porta 3001), sem credenciais. So o CORS nao bastaria: qualquer pagina consegue `Origin: null` com um iframe em sandbox. `/health`, `/compare` e `/verificar-rosto` nao pedem o segredo. Testes: `cpma-facial-service/tests/test_segredo_camera.py`.
- Modelos em `cpma-facial-service/app/data/` (versionados): YuNet (deteccao), Haar cascade (reserva da deteccao) e `faceNet.onnx` (embedding). Um motor por processo (`obter_motor`), carregado na subida. A deteccao roda uma por vez (`_trava_deteccao` em `detect_faces`): duas ao mesmo tempo no mesmo detector do OpenCV derrubam o processo (`test_concorrencia.py`).
- Modo reserva: modelo ausente ou quebrado vira `None` e o motor cai no recurso seguinte. Sem YuNet ou sem rosto valido, usa o Haar cascade. Sem FaceNet (arquivo ausente ou inferencia que falha), nao compara: `_pontuar` levanta `ModeloIndisponivel` e `/compare` responde 503. Nao volte a um substituto por histograma: ele deu confianca 1,0 para imagens totalmente diferentes (B21). `/health` responde 200 com `status: "degradado"` e `reconhecimento: false` (a camera continua servindo). Sem nenhum detector, nenhum rosto e achado e nada confere.
- Vivacidade (`decidir_vivacidade`), nesta ordem: moldura de celular em volta do rosto, reflexo de tela, fracao de pele. E heuristica de imagem, nao prova de vivacidade.
- Subir: `run_facial_service.bat` (libera a porta 8001 e roda `cpma-facial-service/app/main.py`).

Reconhecimento 1:N (`TotemService.processarReconhecimentoFacial`, `POST /totem/reconhecer`):
- So token de Delegado. Percorre todos os apenados com foto, um `compararFaces` por apenado, e devolve o de maior confianca acima do limiar (B11). Grava log `RECONHECIMENTO_FACIAL`. Foto cadastrada ilegivel (`BIOMETRIC_PHOTO_INVALID`) e pulada; se todas forem ilegiveis, o problema e a captura e a busca recusa com 422.
- O custo cresce com o numero de apenados com foto, e cada comparacao e uma chamada HTTP. Sem transacao, uma identificacao por vez (`umaIdentificacaoPorVez`), e uma nova faz a anterior desistir (`ultimaIdentificacao`): a busca que a tela abandonou nao segue ocupando o servico (B12). O painel espera ate 60 s (`PRAZO_IDENTIFICACAO_MS`). Servico facial fora do ar no meio da lista interrompe a busca com erro, nunca vira "nao reconhecido".

## Armadilhas

- Trocar o limiar muda a taxa de erro; nao ha teste que meca acerto com fotos reais.
- Mudar nome ou tipo de campo do `/compare` exige mudar o JSON de contrato, o cliente Java e `cpma-facial-service/app/schemas.py` juntos.
- Fotos grandes em base64 vao e voltam inteiras em cada comparacao, e o 1:N repete a foto capturada N vezes.
- Os testes do servico trocam o motor por dubles (`MotorFalso`): eles provam regras e contrato, nao a qualidade dos modelos.
- Rodar o backend aplica migracoes do Flyway no banco de `CPMA_DB_URL` (padrao: banco local, porta 5432). Os testes do backend usam outro, descartavel (`docker run -d --rm --name cpma-test -p 127.0.0.1:55432:5432 -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=cpma postgres:16-alpine`, e `CPMA_TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/cpma`).

## Como provar

- Servico: em `cpma-facial-service` rode `.venv/bin/python -m pytest -q`.
  - Rotas, limiar e contrato: `cpma-facial-service/tests/test_api.py` (inclui `test_segue_o_contrato_com_o_backend`, que le `contracts/facial-compare.json`).
  - Motor, modo reserva e vivacidade: `cpma-facial-service/tests/test_motor.py`; limites numericos: `cpma-facial-service/tests/test_regras.py`; webcam: `cpma-facial-service/tests/test_camera.py`.
- Cliente Java e contrato: `cpma-backend/src/test/java/br/gov/sp/cpma/BiometriaClientContratoTest.java`; servico fora do ar: `cpma-backend/src/test/java/br/gov/sp/cpma/BiometriaResilienceTest.java`.
- 1:1 e 1:N no servico de dominio: `cpma-backend/src/test/java/br/gov/sp/cpma/TotemServiceTest.java`.
- Quem pode chamar `/totem/reconhecer`: `cpma-backend/src/test/java/br/gov/sp/cpma/ReconhecimentoFacialSecurityTest.java`.
- Captura no Totem: `cpma-desktop-totem/src-web/hooks/useCamera.test.tsx`, `cpma-desktop-totem/src-web/services/facialService.test.ts`.
- Cadastro da foto no painel (webcam, upload, `foto` no pedido): `payloadDoUsuario` tem teste em `cpma-desktop-delegado/src-web/cadastros/formularios.test.ts`; a captura em `CadastroUsuarioView` e o 1:N em `IdentificacaoFacialView`: sem teste.
- Precisao dos modelos com rostos reais e desempenho do 1:N: sem teste.
