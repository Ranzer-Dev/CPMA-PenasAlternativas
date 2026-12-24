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


# ---------- bordas do cabecalho (ub-mode do B80) ----------

def jpeg_minimo(largura, altura, enchimento=b""):
    """SOI e um SOF0 que termina exatamente na largura: o menor JPEG cujo tamanho se le."""
    return b"\xff\xd8" + enchimento + b"\xff\xc0\x00\x11\x08" + altura.to_bytes(2, "big") + largura.to_bytes(2, "big")


def riff(trecho, corpo):
    return b"RIFF" + b"\0" * 4 + b"WEBP" + trecho + corpo


def test_jpeg_que_termina_no_sof_e_com_byte_de_enchimento():
    assert regras.dimensoes_da_imagem(jpeg_minimo(640, 480)) == (640, 480)
    assert regras.dimensoes_da_imagem(jpeg_minimo(640, 480, enchimento=b"\xff")) == (640, 480)


def test_jpeg_com_sof_cortado_nao_tem_dimensoes():
    assert regras.dimensoes_da_imagem(jpeg_minimo(640, 480)[:-1]) is None
    assert regras.dimensoes_da_imagem(b"\xff\xd8\xff\xc0\x00") is None


def test_webp_no_tamanho_minimo_de_cada_tipo():
    vp8 = riff(b"VP8 ", b"\0" * 10 + (640).to_bytes(2, "little") + (480).to_bytes(2, "little"))
    vp8l = riff(b"VP8L", b"\0" * 5 + (639 | 479 << 14).to_bytes(4, "little"))
    vp8x = riff(b"VP8X", b"\0" * 8 + (639).to_bytes(3, "little") + (479).to_bytes(3, "little"))
    assert (len(vp8), len(vp8l), len(vp8x)) == (30, 25, 30)
    for dados in (vp8, vp8l, vp8x):
        assert regras.dimensoes_da_imagem(dados) == (640, 480)


def test_webp_de_tipo_desconhecido_ou_sem_riff_nao_tem_dimensoes():
    assert regras.dimensoes_da_imagem(riff(b"ABCD", b"\0" * 14)) is None
    sem_riff = b"XXXX" + riff(b"VP8X", b"\0" * 8 + (639).to_bytes(3, "little") + (479).to_bytes(3, "little"))[4:]
    assert regras.dimensoes_da_imagem(sem_riff) is None


def test_bmp_no_tamanho_minimo_e_de_cima_para_baixo():
    def bmp(largura, altura):
        return b"BM" + b"\0" * 16 + largura.to_bytes(4, "little") + altura.to_bytes(4, "little", signed=True)
    assert len(bmp(640, 480)) == 26
    assert regras.dimensoes_da_imagem(bmp(640, 480)) == (640, 480)
    assert regras.dimensoes_da_imagem(bmp(640, -480)) == (640, 480)


@pytest.mark.parametrize("largura, altura, aceita", [
    (1, 1, True), (0, 10, False), (10, 0, False),
    (regras.LIMITE_PIXELS_DA_IMAGEM, 1, True), (regras.LIMITE_PIXELS_DA_IMAGEM + 1, 1, False),
])
def test_pixels_aceitos_nas_bordas(largura, altura, aceita):
    assert regras.pixels_aceitos(largura, altura) is aceita


def test_arquivo_exatamente_no_limite_de_bytes_e_aceito(motor, monkeypatch):
    imagem = png(10, 10)
    monkeypatch.setattr(regras, "LIMITE_BYTES_DA_IMAGEM", len(imagem))
    assert motor.decode_image_from_bytes(imagem).shape[:2] == (10, 10)
    monkeypatch.setattr(regras, "LIMITE_BYTES_DA_IMAGEM", len(imagem) - 1)
    with pytest.raises(ValueError, match="grande demais"):
        motor.decode_image_from_bytes(imagem)


def test_imagem_com_o_lado_de_trabalho_exato_nao_e_copiada():
    from app.biometrics import _reduzir
    no_limite = np.zeros((regras.LADO_DE_TRABALHO, 100, 3), np.uint8)
    assert _reduzir(no_limite) is no_limite
    assert _reduzir(np.zeros((regras.LADO_DE_TRABALHO + 1, 100, 3), np.uint8)).shape[0] == regras.LADO_DE_TRABALHO
