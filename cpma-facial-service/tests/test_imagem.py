"""B80: imagem vazia, grande demais em bytes ou em pixels, e reducao para o tamanho de trabalho."""
import base64

import cv2
import numpy as np
import pytest
from fastapi.testclient import TestClient

from app import regras
from app.biometrics import BiometricEngine
from app.main import app, obter_motor


@pytest.fixture
def motor():
    return BiometricEngine(yunet_path="/nao/existe", facenet_path="/nao/existe", cascade_path="/nao/existe")


def png(altura, largura):
    return cv2.imencode(".png", np.zeros((altura, largura, 3), np.uint8), [cv2.IMWRITE_PNG_COMPRESSION, 9])[1].tobytes()


@pytest.mark.parametrize("texto", ["", "data:image/jpeg;base64,", "   "])
def test_base64_vazio_e_imagem_ilegivel(motor, texto):
    with pytest.raises(ValueError, match="vazia"):
        motor.decode_image_from_base64(texto)


def test_bytes_vazios_e_imagem_ilegivel(motor):
    with pytest.raises(ValueError, match="vazia"):
        motor.decode_image_from_bytes(b"")


def test_arquivo_grande_demais_e_recusado_antes_de_decodificar(motor):
    with pytest.raises(ValueError, match="grande demais"):
        motor.decode_image_from_bytes(b"\x89PNG" + b"0" * regras.LIMITE_BYTES_DA_IMAGEM)


def test_png_pequeno_que_descomprime_em_imagem_enorme_e_recusado(motor):
    bomba = png(7000, 7000)  # 49 Mpx em poucas centenas de KiB
    assert len(bomba) < regras.LIMITE_BYTES_DA_IMAGEM
    with pytest.raises(ValueError):
        motor.decode_image_from_bytes(bomba)


def test_imagem_grande_e_reduzida_mantendo_a_proporcao(motor):
    img = motor.decode_image_from_bytes(png(2000, 3000))
    assert img.shape[:2] == (853, 1280)


def test_imagem_pequena_fica_como_esta(motor):
    assert motor.decode_image_from_bytes(png(480, 640)).shape[:2] == (480, 640)


@pytest.mark.parametrize("img", ["", "data:image/jpeg;base64,"])
def test_compare_com_imagem_vazia_e_400(motor, img):
    ok = base64.b64encode(png(10, 10)).decode()
    app.dependency_overrides[obter_motor] = lambda: motor
    try:
        r = TestClient(app, raise_server_exceptions=False).post("/compare", json={"imageA": img, "imageB": ok, "threshold": 0.6})
    finally:
        app.dependency_overrides.clear()
    assert r.status_code == 400, r.text[:200]


# ---------- dimensoes lidas do cabecalho, sem decodificar ----------

def codificada(ext, altura, largura):
    return cv2.imencode(ext, np.zeros((altura, largura, 3), np.uint8))[1].tobytes()


@pytest.mark.parametrize("ext", [".png", ".jpg", ".bmp", ".webp"])
def test_dimensoes_do_cabecalho(ext):
    assert regras.dimensoes_da_imagem(codificada(ext, 30, 70)) == (70, 30)


def test_webp_sem_perda_e_estendido():
    sem_perda = cv2.imencode(".webp", np.zeros((30, 70, 3), np.uint8), [cv2.IMWRITE_WEBP_QUALITY, 101])[1].tobytes()
    assert regras.dimensoes_da_imagem(sem_perda) == (70, 30)
    vp8x = b"RIFF" + b"\x00" * 4 + b"WEBPVP8X" + b"\x0a\x00\x00\x00" + b"\x00" * 4 + (69).to_bytes(3, "little") + (29).to_bytes(3, "little")
    assert regras.dimensoes_da_imagem(vp8x) == (70, 30)


@pytest.mark.parametrize("dados", [b"", b"GIF89a....", b"\x89PNG\r\n\x1a\n", b"\xff\xd8\xff\xe0\x00", b"texto qualquer"])
def test_cabecalho_desconhecido_ou_cortado_nao_tem_dimensoes(dados):
    assert regras.dimensoes_da_imagem(dados) is None


def test_formato_desconhecido_e_recusado(motor):
    with pytest.raises(ValueError, match="Formato"):
        motor.decode_image_from_bytes(b"GIF89a" + b"\x00" * 100)


def test_bomba_e_recusada_mesmo_com_o_opencv_usado_antes():
    # o limite do OpenCV por variavel de ambiente so vale se definido antes do primeiro uso; o cabecalho vale sempre
    assert regras.dimensoes_da_imagem(png(7000, 7000)) == (7000, 7000)
    assert not regras.pixels_aceitos(7000, 7000)
    assert regras.pixels_aceitos(6000, 4000)
