---
paths:
  - "cpma-facial-service/**"
---

# Regras do servico facial (Python, FastAPI, OpenCV, YuNet, FaceNet ONNX)

Detalhes: [biometria](../../docs/ia/biometria.md), [api](../../docs/ia/api.md), [testes](../../docs/ia/testes.md).

- Escuta so em `127.0.0.1:8001` (`cpma-facial-service/app/main.py`). Nao mude o host para `0.0.0.0`.
- Rotas: GET `/health`, `/camera/stream`, `/camera/capture`; POST `/verificar-rosto`, `/compare` (`/detect` e `/camera/release` sairam no B97). O backend usa `/compare` e `/verificar-rosto` (`BiometriaClientService`).
- Contrato do `/compare` em `contracts/facial-compare.json`. Mudou `cpma-facial-service/app/schemas.py`? Rode `BiometriaClientContratoTest` no backend e `cpma-facial-service/tests/test_api.py` aqui.
- `threshold` valido: maior que 0 e ate 1; padrao 0.65. O backend le so `match` e `confidence` da resposta.
- Imagem em base64 puro ou data URI: `bytes_do_base64`, em `cpma-facial-service/app/regras.py`. Imagem ilegivel vira `ValueError` e 400.
- Regras puras (proporcao, vivacidade, normalizacao, similaridade) ficam em `cpma-facial-service/app/regras.py`; o motor com modelos em `cpma-facial-service/app/biometrics.py`; a webcam em `cpma-facial-service/app/camera.py`. Regra nova entra em `regras.py` com teste.
- Os modelos ficam em `cpma-facial-service/app/data/`; nao os apague nem os troque sem rodar `cpma-facial-service/tests/test_motor.py`.
- O totem empacota esta pasta (`extraResources` em `cpma-desktop-totem/package.json`): arquivo novo precisa de caminho relativo.
- `/camera/*` exige `X-CPMA-Camera` com o segredo de `cpma-facial-service/app/segredo.py`, posto pelo Electron do totem (B79). Rota nova que leia a webcam fica sob `/camera/`. Nao volte o CORS para `*`.
- Prova: em `cpma-facial-service`, `.venv/bin/python -m pytest -q`.
