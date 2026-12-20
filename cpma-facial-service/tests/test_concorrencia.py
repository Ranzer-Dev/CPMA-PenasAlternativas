"""O mesmo motor atende o video do Totem e o /compare ao mesmo tempo; os detectores do OpenCV nao aceitam isso."""
import os
import subprocess
import sys

from fastapi.testclient import TestClient

from app import main

RAIZ = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# Em outro processo: a falha e uma queda do interpretador (SIGSEGV), que derrubaria o proprio pytest.
DUAS_DETECCOES = r"""
import sys, threading
sys.path.insert(0, sys.argv[1])
import numpy as np
from app.biometrics import BiometricEngine
motor = BiometricEngine()
assert motor.detector_yunet is not None
motor._detectar_cascade = lambda img: []
sorteio = np.random.default_rng(1)
quadro_do_video = sorteio.integers(0, 255, (480, 640, 3), dtype=np.uint8)
foto_do_compare = sorteio.integers(0, 255, (1200, 900, 3), dtype=np.uint8)
def analisar(img):
    for _ in range(60):
        motor.detect_faces(img)
linhas = [threading.Thread(target=analisar, args=(i,)) for i in (quadro_do_video, foto_do_compare)]
[t.start() for t in linhas]; [t.join() for t in linhas]
print('OK')
"""


def test_duas_deteccoes_simultaneas_nao_derrubam_o_servico():
    r = subprocess.run([sys.executable, "-I", "-c", DUAS_DETECCOES, RAIZ], capture_output=True, text=True, timeout=300)
    assert r.returncode == 0 and "OK" in r.stdout, f"codigo de saida {r.returncode}; {r.stderr[:300]}"


def test_motor_e_camera_ficam_prontos_na_subida(monkeypatch):
    """Criados na primeira requisicao, dois pedidos simultaneos criariam dois motores, cada um com a sua trava."""
    criados = []
    monkeypatch.setattr(main, "obter_motor", lambda: criados.append("motor"))
    monkeypatch.setattr(main, "obter_camera", lambda: criados.append("camera"))
    with TestClient(main.app):
        assert criados == ["motor", "camera"]
