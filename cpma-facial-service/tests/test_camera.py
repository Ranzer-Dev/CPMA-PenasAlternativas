"""CameraDevice com uma webcam falsa e um motor falso."""
import base64

import cv2
import numpy as np

from app import camera as modulo
from app.biometrics import Analise
from app.camera import CameraDevice

QUADRO = np.full((40, 40, 3), 90, dtype=np.uint8)


class CapFalsa:
    def __init__(self, aberta=True, quadro=QUADRO):
        self.aberta, self.quadro, self.leituras, self.solta = aberta, quadro, 0, False

    def isOpened(self):
        return self.aberta

    def read(self):
        self.leituras += 1
        return (self.quadro is not None), (None if self.quadro is None else self.quadro.copy())

    def release(self):
        self.solta = True


class MotorFalso:
    def __init__(self, analise):
        self.analise = analise

    def analisar(self, img):
        return self.analise


def com_cap(monkeypatch, cap):
    monkeypatch.setattr(modulo.cv2, "VideoCapture", lambda *a: cap)


def test_captura_sem_video_le_um_quadro_e_analisa(monkeypatch):
    cap = CapFalsa()
    com_cap(monkeypatch, cap)
    foto = CameraDevice(MotorFalso(Analise([(1, 2, 3, 4)], True, "VIVACIDADE_CONFIRMADA"))).capture_snapshot()

    assert cap.leituras == 1
    assert foto["success"] is True
    assert foto["base64"] == "data:image/jpeg;base64," + foto["rawBase64"]
    assert cv2.imdecode(np.frombuffer(base64.b64decode(foto["rawBase64"]), np.uint8), cv2.IMREAD_COLOR).shape == (40, 40, 3)
    assert (foto["faceDetected"], foto["count"], foto["isLive"], foto["spoofReason"]) == (True, 1, True, "VIVACIDADE_CONFIRMADA")
    assert foto["boundingBoxes"] == [{"x": 1, "y": 2, "width": 3, "height": 4}]


def test_captura_reaproveita_o_ultimo_quadro_limpo_do_video(monkeypatch):
    cap = CapFalsa()
    com_cap(monkeypatch, cap)
    camera = CameraDevice(MotorFalso(Analise([(5, 5, 20, 20)], False, "PELE")))

    ok, jpeg, rostos = camera.read_live_frame()
    assert (ok, rostos) == (True, 1)
    assert jpeg[:2] == b"\xff\xd8"
    assert np.array_equal(camera.last_clean_frame, QUADRO)  # sem as marcacoes do video

    camera.capture_snapshot()
    assert cap.leituras == 1  # nao leu de novo


def test_sem_webcam(monkeypatch):
    com_cap(monkeypatch, CapFalsa(aberta=False))
    camera = CameraDevice(MotorFalso(Analise([], True, None)))
    assert camera.capture_snapshot() is None
    assert camera.read_live_frame() == (False, None, 0)


def test_quadro_vazio(monkeypatch):
    com_cap(monkeypatch, CapFalsa(quadro=None))
    assert CameraDevice(MotorFalso(Analise([], True, None))).capture_snapshot() is None


def test_release_solta_a_webcam(monkeypatch):
    cap = CapFalsa()
    com_cap(monkeypatch, cap)
    camera = CameraDevice(MotorFalso(Analise([], True, None)))
    camera.read_live_frame()
    camera.release_device()
    assert cap.solta and camera.cap is None


def test_mjpeg_entrega_quadros_e_solta_a_webcam_ao_fechar(monkeypatch):
    cap = CapFalsa()
    com_cap(monkeypatch, cap)
    monkeypatch.setattr(modulo.time, "sleep", lambda s: None)
    fluxo = CameraDevice(MotorFalso(Analise([], True, None))).mjpeg()
    parte = next(fluxo)
    assert parte.startswith(b"--frame\r\nContent-Type: image/jpeg\r\n\r\n\xff\xd8")
    fluxo.close()
    assert cap.solta


class Abridor:
    """Substitui cv2.VideoCapture e registra as chamadas; devolve as caps da fila."""
    def __init__(self, *caps):
        self.caps, self.chamadas = list(caps), []

    def __call__(self, *args):
        self.chamadas.append(args)
        return self.caps.pop(0)


def test_abre_a_camera_0_com_dshow_uma_vez_so(monkeypatch):
    abridor = Abridor(CapFalsa())
    monkeypatch.setattr(modulo.cv2, "VideoCapture", abridor)
    camera = CameraDevice(MotorFalso(Analise([], True, None)))
    camera.read_live_frame()
    camera.read_live_frame()
    assert abridor.chamadas == [(0, cv2.CAP_DSHOW)]


def test_sem_dshow_tenta_o_backend_padrao(monkeypatch):
    padrao = CapFalsa()
    abridor = Abridor(CapFalsa(aberta=False), padrao)
    monkeypatch.setattr(modulo.cv2, "VideoCapture", abridor)
    camera = CameraDevice(MotorFalso(Analise([], True, None)))
    assert camera.read_live_frame()[0] is True
    assert abridor.chamadas == [(0, cv2.CAP_DSHOW), (0,)]
    assert camera.cap is padrao


def test_leitura_que_falha_mesmo_trazendo_quadro_e_descartada(monkeypatch):
    cap = CapFalsa()
    cap.read = lambda: (False, QUADRO.copy())
    com_cap(monkeypatch, cap)
    assert CameraDevice(MotorFalso(Analise([], True, None))).capture_snapshot() is None


def test_captura_sem_rosto(monkeypatch):
    com_cap(monkeypatch, CapFalsa())
    foto = CameraDevice(MotorFalso(Analise([], True, None))).capture_snapshot()
    assert (foto["faceDetected"], foto["count"], foto["boundingBoxes"]) == (False, 0, [])


def test_mjpeg_espera_a_camera_e_segue(monkeypatch):
    camera = CameraDevice(MotorFalso(Analise([], True, None)))
    leituras = iter([(False, None, 0), (True, b"jpeg", 0)])
    monkeypatch.setattr(camera, "read_live_frame", lambda: next(leituras))
    esperas = []
    monkeypatch.setattr(modulo.time, "sleep", esperas.append)
    assert next(camera.mjpeg()) == b"--frame\r\nContent-Type: image/jpeg\r\n\r\njpeg\r\n"
    # B98 (L12-13): o nome diz "espera": sem quadro, dorme antes de ler de novo, em vez de girar a CPU
    assert esperas == [0.05]


def cor(frame, x, y):
    return tuple(int(c) for c in frame[y, x])


def test_marca_o_rosto_principal_vivo_em_verde_e_os_outros_em_cinza():
    frame = np.zeros((120, 160, 3), dtype=np.uint8)
    modulo._marcar_rostos(frame, Analise([(20, 50, 30, 30), (100, 60, 20, 20)], True, None))
    assert cor(frame, 20, 50) == modulo.VERDE
    assert cor(frame, 50, 80) == modulo.VERDE          # canto oposto: x + w, y + h
    assert cor(frame, 120, 80) == modulo.CINZA         # segundo rosto
    assert cor(frame, 100, 60) == modulo.CINZA
    assert np.any(np.all(frame[:40, :, :] == modulo.VERDE, axis=2))  # rotulo acima da caixa (base em y - 8)


def test_marca_o_rosto_principal_falso_em_vermelho():
    frame = np.zeros((120, 160, 3), dtype=np.uint8)
    modulo._marcar_rostos(frame, Analise([(20, 50, 30, 30)], False, "MOLDURA"))
    assert cor(frame, 50, 80) == modulo.VERMELHO


# B22: com a webcam travada ou liberada, a captura nao pode devolver o quadro da pessoa anterior
def _quadro(valor):
    return np.full((40, 40, 3), valor, np.uint8)


def _media_da_foto(foto):
    img = cv2.imdecode(np.frombuffer(base64.b64decode(foto["rawBase64"]), np.uint8), cv2.IMREAD_COLOR)
    return int(img.mean())


def test_quadro_da_pessoa_anterior_nao_vaza_depois_de_liberar_a_camera(monkeypatch):
    caps = {"atual": CapFalsa(quadro=_quadro(200))}  # rosto da pessoa A
    monkeypatch.setattr(modulo.cv2, "VideoCapture", lambda *a: caps["atual"])
    camera = CameraDevice(MotorFalso(Analise([], True, None)))
    assert camera.read_live_frame()[0]
    camera.release_device()  # fim da sessao de A
    caps["atual"] = CapFalsa(quadro=_quadro(30))  # pessoa B diante da camera
    foto = camera.capture_snapshot()
    assert foto is not None and _media_da_foto(foto) == 30


def test_camera_que_para_de_entregar_quadros_nao_devolve_o_ultimo(monkeypatch):
    cap = CapFalsa(quadro=_quadro(200))
    com_cap(monkeypatch, cap)
    camera = CameraDevice(MotorFalso(Analise([], True, None)))
    assert camera.read_live_frame()[0]
    cap.quadro = None  # webcam travou
    assert camera.read_live_frame() == (False, None, 0)
    assert camera.capture_snapshot() is None


def test_quadro_guardado_com_mais_de_1_s_nao_e_reaproveitado(monkeypatch):
    cap = CapFalsa(quadro=_quadro(200))
    com_cap(monkeypatch, cap)
    agora = {"t": 1000.0}
    monkeypatch.setattr(modulo.time, "monotonic", lambda: agora["t"])
    camera = CameraDevice(MotorFalso(Analise([], True, None)))
    assert camera.read_live_frame()[0]
    cap.quadro = _quadro(30)
    agora["t"] += 1.5  # o video parou de ser lido, a camera ainda entrega quadro novo
    foto = camera.capture_snapshot()
    assert foto is not None and _media_da_foto(foto) == 30
