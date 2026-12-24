"""Endpoints HTTP com motor e camera falsos (sem modelos, sem webcam)."""
import base64

import pytest
from fastapi.testclient import TestClient

from app.biometrics import Analise, ModeloIndisponivel, ResultadoComparacao
from app import segredo
from app.main import app, obter_camera, obter_motor

IMG = base64.b64encode(b"imagem").decode()


class MotorFalso:
    reconhecimento_disponivel = True

    def __init__(self, resultado=None, analise=None, erro=None):
        self.resultado = resultado or ResultadoComparacao(True, 0.91, True, "VIVACIDADE_CONFIRMADA")
        self.analise = analise or Analise([(1, 2, 3, 4), (5, 6, 7, 8)], False, "REFLEXO_ESPECULAR_DE_TELA_DETECTADO")
        self.erro = erro
        self.decodificados = []
        self.limiar = None

    def decode_image_from_base64(self, texto):
        if self.erro:
            raise self.erro
        self.decodificados.append(("base64", texto))
        return texto

    def decode_image_from_bytes(self, dados):
        if self.erro:
            raise self.erro
        self.decodificados.append(("bytes", dados))
        return dados

    def comparar(self, a, b, limiar):
        self.limiar = limiar
        if isinstance(self.resultado, Exception):
            raise self.resultado
        return self.resultado

    def analisar(self, img):
        return self.analise


class CameraFalsa:
    def __init__(self, foto=None):
        self.foto = foto
        self.liberada = False

    def capture_snapshot(self):
        return self.foto

    def release_device(self):
        self.liberada = True


@pytest.fixture
def cliente():
    yield TestClient(app, headers={segredo.CABECALHO: segredo.obter_segredo()})
    app.dependency_overrides.clear()


def usar(motor=None, camera=None):
    if motor is not None:
        app.dependency_overrides[obter_motor] = lambda: motor
    if camera is not None:
        app.dependency_overrides[obter_camera] = lambda: camera


# ---------- /compare ----------

def test_compare_devolve_o_resultado_do_motor_e_ecoa_o_limiar(cliente):
    motor = MotorFalso()
    usar(motor)
    r = cliente.post("/compare", json={"imageA": IMG, "imageB": IMG, "threshold": 0.7})
    assert r.status_code == 200
    assert r.json() == {"match": True, "confidence": 0.91, "threshold": 0.7,
                        "isLive": True, "spoofReason": "VIVACIDADE_CONFIRMADA"}
    assert motor.limiar == 0.7


def test_compare_sem_limiar_usa_065(cliente):
    motor = MotorFalso()
    usar(motor)
    assert cliente.post("/compare", json={"imageA": IMG, "imageB": IMG}).json()["threshold"] == 0.65
    assert motor.limiar == 0.65


@pytest.mark.parametrize("limiar", [0, -0.5, 1.01])
def test_compare_recusa_limiar_fora_de_0_a_1(cliente, limiar):
    usar(MotorFalso())
    assert cliente.post("/compare", json={"imageA": IMG, "imageB": IMG, "threshold": limiar}).status_code == 422


def test_compare_sem_imagem_e_422(cliente):
    usar(MotorFalso())
    assert cliente.post("/compare", json={"imageA": IMG}).status_code == 422


def test_compare_imagem_invalida_e_400_com_a_mensagem(cliente):
    usar(MotorFalso(erro=ValueError("Unable to decode image from provided base64 string")))
    r = cliente.post("/compare", json={"imageA": IMG, "imageB": IMG})
    assert r.status_code == 400
    assert r.json()["detail"] == "Unable to decode image from provided base64 string"


def test_compare_erro_inesperado_e_500(cliente):
    usar(MotorFalso(erro=RuntimeError("falhou")))
    r = cliente.post("/compare", json={"imageA": IMG, "imageB": IMG})
    assert r.status_code == 500
    assert r.json()["detail"] == "Erro ao comparar faces: falhou"


# ---------- /detect ----------

def test_detect_sem_imagem_e_422(cliente):
    usar(MotorFalso())
    r = cliente.post("/detect", data={})
    assert r.status_code == 422
    assert r.json()["detail"] == "Nenhuma imagem fornecida via arquivo ou base64."


def test_detect_por_base64_devolve_a_analise(cliente):
    motor = MotorFalso()
    usar(motor)
    r = cliente.post("/detect", data={"base64_image": IMG})
    assert r.status_code == 200
    assert r.json() == {"faceDetected": True, "count": 2,
                        "boundingBoxes": [{"x": 1, "y": 2, "width": 3, "height": 4}, {"x": 5, "y": 6, "width": 7, "height": 8}],
                        "isLive": False, "spoofReason": "REFLEXO_ESPECULAR_DE_TELA_DETECTADO"}
    assert motor.decodificados == [("base64", IMG)]


def test_detect_arquivo_tem_prioridade_sobre_base64(cliente):
    motor = MotorFalso(analise=Analise([], True, None))
    usar(motor)
    r = cliente.post("/detect", data={"base64_image": IMG}, files={"file": ("f.jpg", b"conteudo", "image/jpeg")})
    assert r.json() == {"faceDetected": False, "count": 0, "boundingBoxes": [], "isLive": True, "spoofReason": None}
    assert motor.decodificados == [("bytes", b"conteudo")]


@pytest.mark.parametrize("erro, status, detalhe", [
    (ValueError("Unable to decode image from provided raw bytes"), 400, "Unable to decode image from provided raw bytes"),
    (RuntimeError("x"), 500, "Erro interno de processamento facial: x"),
])
def test_detect_erros(cliente, erro, status, detalhe):
    usar(MotorFalso(erro=erro))
    r = cliente.post("/detect", data={"base64_image": IMG})
    assert (r.status_code, r.json()["detail"]) == (status, detalhe)


# ---------- camera ----------

def test_capture_devolve_a_foto(cliente):
    usar(camera=CameraFalsa(foto={"success": True, "rawBase64": "abc"}))
    assert cliente.get("/camera/capture").json() == {"success": True, "rawBase64": "abc"}


def test_capture_sem_webcam_e_500(cliente):
    usar(camera=CameraFalsa(foto=None))
    r = cliente.get("/camera/capture")
    assert (r.status_code, r.json()["detail"]) == (500, "Nao foi possivel acessar a webcam local.")


def test_release_libera_a_camera(cliente):
    camera = CameraFalsa()
    usar(camera=camera)
    assert cliente.post("/camera/release").json() == {"status": "released"}
    assert camera.liberada


def test_health(cliente):
    usar(motor=MotorFalso())
    assert cliente.get("/health").json() == {
        "status": "ok", "service": "cpma-facial-service", "version": "1.0.0", "reconhecimento": True}


def test_health_sem_o_modelo_de_reconhecimento_avisa_degradado(cliente):
    # B21: o /health dizia "ok" mesmo decidindo identidade por tons de cinza
    motor = MotorFalso()
    motor.reconhecimento_disponivel = False
    usar(motor=motor)
    r = cliente.get("/health")
    assert r.status_code == 200  # a camera continua servindo
    assert r.json()["status"] == "degradado" and r.json()["reconhecimento"] is False


def test_compare_sem_o_modelo_de_reconhecimento_e_503(cliente):
    usar(motor=MotorFalso(resultado=ModeloIndisponivel("sem modelo")))
    r = cliente.post("/compare", json={"imageA": IMG, "imageB": IMG})
    assert r.status_code == 503
    assert "reconhecimento" in r.json()["detail"]


def test_detect_com_um_rosto_so(cliente):
    usar(MotorFalso(analise=Analise([(1, 2, 3, 4)], True, "VIVACIDADE_CONFIRMADA")))
    corpo = cliente.post("/detect", data={"base64_image": IMG}).json()
    assert (corpo["faceDetected"], corpo["count"]) == (True, 1)


def test_segue_o_contrato_com_o_backend(cliente):
    import json
    from pathlib import Path
    contrato = json.loads((Path(__file__).resolve().parents[2] / "contracts" / "facial-compare.json").read_text(encoding="utf-8"))
    r = contrato["resposta"]
    usar(MotorFalso(resultado=ResultadoComparacao(r["match"], r["confidence"], r["isLive"], r["spoofReason"])))
    assert cliente.post("/compare", json=contrato["pedido"]).json() == r


# ---------- /verificar-rosto (B46: o cadastro confere a foto antes de gravar) ----------
def test_verificar_rosto_conta_os_rostos(cliente):
    usar(MotorFalso(analise=Analise([(1, 2, 3, 4)], True, None)))
    assert cliente.post("/verificar-rosto", json={"image": IMG}).json() == {"rostos": 1}


def test_verificar_rosto_sem_rosto_e_zero(cliente):
    usar(MotorFalso(analise=Analise([], True, None)))
    assert cliente.post("/verificar-rosto", json={"image": IMG}).json() == {"rostos": 0}


def test_verificar_rosto_imagem_ilegivel_e_400(cliente):
    usar(MotorFalso(erro=ValueError("Unable to decode image")))
    assert cliente.post("/verificar-rosto", json={"image": "isto nao e imagem"}).status_code == 400


def test_verificar_rosto_sem_detector_e_503(cliente):
    motor = MotorFalso()
    motor.deteccao_disponivel = False
    usar(motor)
    assert cliente.post("/verificar-rosto", json={"image": IMG}).status_code == 503
