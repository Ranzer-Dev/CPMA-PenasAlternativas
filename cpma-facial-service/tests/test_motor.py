"""BiometricEngine.comparar e analisar com deteccao, vivacidade e embedding trocados por dubles (sem modelos)."""
import cv2
import numpy as np
import pytest

from app import regras
from app.biometrics import BiometricEngine, ModeloIndisponivel

IMG_A = np.full((120, 120, 3), 100, dtype=np.uint8)
IMG_B = np.full((120, 120, 3), 101, dtype=np.uint8)
ROSTO = (10, 10, 80, 80)


@pytest.fixture
def motor():
    m = BiometricEngine(yunet_path="/nao/existe", facenet_path="/nao/existe", cascade_path="/nao/existe")
    assert m.detector_yunet is None and m.face_cascade is None and m.facenet_session is None
    return m


def preparar(motor, monkeypatch, rostos_a, rostos_b, vivo=(True, regras.VIVO, 0.9), embeddings=None):
    monkeypatch.setattr(motor, "detect_faces", lambda img: rostos_a if img is IMG_A else rostos_b)
    monkeypatch.setattr(motor, "check_anti_spoofing", lambda img, caixa: vivo)
    if embeddings is not None:
        fila = list(embeddings)
        monkeypatch.setattr(motor, "get_facenet_embedding", lambda crop: fila.pop(0))


def test_sem_modelos_nao_ha_rostos(motor):
    assert motor.detect_faces(IMG_A) == []


def test_sem_rosto_em_a_nao_confere_e_nao_conta_como_vivo(motor, monkeypatch):
    preparar(motor, monkeypatch, [], [ROSTO])
    r = motor.comparar(IMG_A, IMG_B, 0.65)
    assert (r.match, r.confidence, r.is_live, r.spoof_reason) == (False, 0.0, False, regras.SEM_ROSTO)


def test_rosto_a_nao_vivo_nao_confere(motor, monkeypatch):
    preparar(motor, monkeypatch, [ROSTO], [ROSTO], vivo=(False, regras.MOLDURA, 0.15))
    r = motor.comparar(IMG_A, IMG_B, 0.65)
    assert (r.match, r.confidence, r.is_live, r.spoof_reason) == (False, 0.0, False, regras.MOLDURA)


def test_sem_rosto_em_b_nao_confere_mas_informa_vivacidade_de_a(motor, monkeypatch):
    preparar(motor, monkeypatch, [ROSTO], [])
    r = motor.comparar(IMG_A, IMG_B, 0.65)
    assert (r.match, r.confidence, r.is_live, r.spoof_reason) == (False, 0.0, True, regras.VIVO)


@pytest.mark.parametrize("b, limiar, confere, confianca", [
    ([0.6, 0.8], 0.65, False, 0.6),    # cos([1,0],[0.6,0.8]) = 0.6 < 0.65
    ([0.6, 0.8], 0.6, True, 0.6),      # exatamente no limiar confere
    ([0.6, 0.8], 0.6001, False, 0.6),
    ([1.0, 0.0], 0.99, True, 1.0),
])
def test_com_embeddings_usa_o_cosseno(motor, monkeypatch, b, limiar, confere, confianca):
    preparar(motor, monkeypatch, [ROSTO], [ROSTO], embeddings=[np.array([1.0, 0.0]), np.array(b)])
    r = motor.comparar(IMG_A, IMG_B, limiar)
    assert (r.match, r.confidence, r.is_live) == (confere, confianca, True)


def test_sem_facenet_recusa_em_vez_de_comparar_tons_de_cinza(motor, monkeypatch):
    # B21: sem o modelo, imagens totalmente diferentes davam confianca 1,0 pelo histograma
    preparar(motor, monkeypatch, [ROSTO], [ROSTO])
    gradiente = np.tile(np.arange(120, dtype=np.uint8)[:, None, None], (1, 120, 3))
    monkeypatch.setattr(motor, "detect_faces", lambda img: [ROSTO])
    with pytest.raises(ModeloIndisponivel):
        motor.comparar(gradiente, gradiente.copy(), 0.65)


def test_sem_o_arquivo_do_modelo_o_motor_diz_que_nao_reconhece():
    m = BiometricEngine(facenet_path="/nao/existe/faceNet.onnx")
    assert m.reconhecimento_disponivel is False


def test_analisar_sem_rosto(motor, monkeypatch):
    monkeypatch.setattr(motor, "detect_faces", lambda img: [])
    a = motor.analisar(IMG_A)
    assert (a.rostos, a.is_live, a.spoof_reason) == ([], False, regras.SEM_ROSTO)


def test_analisar_avalia_so_o_maior_rosto(motor, monkeypatch):
    vistos = []
    monkeypatch.setattr(motor, "detect_faces", lambda img: [ROSTO, (0, 0, 10, 10)])
    monkeypatch.setattr(motor, "check_anti_spoofing", lambda img, caixa: vistos.append(caixa) or (False, regras.PELE, 0.35))
    a = motor.analisar(IMG_A)
    assert vistos == [ROSTO]
    assert (a.is_live, a.spoof_reason, len(a.rostos)) == (False, regras.PELE, 2)


def test_vivacidade_com_regiao_vazia(motor):
    assert motor.check_anti_spoofing(IMG_A, (500, 500, 10, 10)) == (False, regras.ROSTO_INVALIDO, 0.0)


def test_pele_sem_moldura_e_sem_reflexo_e_viva(motor):
    pele = np.zeros((200, 200, 3), dtype=np.uint8)
    pele[:] = (120, 150, 210)  # BGR de tom de pele: Cr e Cb dentro da faixa
    vivo, motivo, _ = motor.check_anti_spoofing(pele, (60, 60, 80, 80))
    assert (vivo, motivo) == (True, regras.VIVO)


def test_reflexo_de_tela(motor):
    branco = np.full((200, 200, 3), 255, dtype=np.uint8)
    assert motor.check_anti_spoofing(branco, (60, 60, 80, 80))[1] == regras.REFLEXO


def test_carrega_os_modelos_do_projeto():
    m = BiometricEngine()
    assert m.detector_yunet is not None and m.face_cascade is not None and m.facenet_session is not None
    assert m.yunet_path.endswith("face_detection_yunet_2023mar.onnx")
    assert m.cascade_path.endswith("haarcascade_frontalface_alt.xml")


def test_modelo_quebrado_fica_none(tmp_path):
    quebrado = tmp_path / "quebrado.onnx"
    quebrado.write_bytes(b"nao e um modelo")
    m = BiometricEngine(yunet_path=str(quebrado), facenet_path=str(quebrado), cascade_path="/nao/existe")
    assert m.detector_yunet is None and m.facenet_session is None and m.face_cascade is None


def test_embedding_do_facenet_e_unitario():
    m = BiometricEngine()
    rosto = np.random.default_rng(0).integers(0, 255, (160, 160, 3), dtype=np.uint8)
    emb = m.get_facenet_embedding(rosto)
    assert emb is not None and abs(float(np.linalg.norm(emb)) - 1.0) < 1e-4


def test_sem_facenet_nao_ha_embedding(motor):
    assert motor.get_facenet_embedding(IMG_A) is None


class YunetFalso:
    def __init__(self, faces=None, erro=None):
        self.faces, self.erro, self.tamanho = faces, erro, None

    def setInputSize(self, tamanho):
        self.tamanho = tamanho

    def detect(self, img):
        if self.erro:
            raise self.erro
        return 1, self.faces


def linha_yunet(x, y, w, h, score):
    return [x, y, w, h] + [0.0] * 10 + [score]


def test_yunet_filtra_e_ordena_pelo_tamanho(motor):
    motor.detector_yunet = YunetFalso(np.array([
        linha_yunet(1.7, 2.2, 60, 60, 0.9),
        linha_yunet(5, 5, 59, 80, 0.99),     # estreito demais
        linha_yunet(9, 9, 100, 120, 0.8),
        linha_yunet(3, 3, 90, 90, 0.5),      # score baixo
    ], dtype=np.float32))
    assert motor.detect_faces(IMG_A) == [(9, 9, 100, 120), (1, 2, 60, 60)]
    assert motor.detector_yunet.tamanho == (120, 120)


@pytest.mark.parametrize("yunet", [YunetFalso(faces=None), YunetFalso(erro=RuntimeError("falhou"))])
def test_yunet_sem_rostos_ou_com_erro_cai_no_cascade(motor, yunet):
    motor.detector_yunet = yunet
    motor.face_cascade = type("Cascade", (), {"detectMultiScale": lambda self, *a, **k: [(4, 4, 80, 90), (0, 0, 80, 300)]})()
    assert motor.detect_faces(IMG_A) == [(4, 4, 80, 90)]


def test_inferencia_que_falha_recusa_em_vez_de_comparar_tons_de_cinza(motor, monkeypatch):
    preparar(motor, monkeypatch, [ROSTO], [ROSTO], embeddings=[np.array([1.0, 0.0]), None])
    with pytest.raises(ModeloIndisponivel):
        motor.comparar(IMG_A, IMG_A.copy(), 0.65)


def test_fracao_de_pele_usa_cr_e_cb_nao_o_brilho():
    from app.biometrics import _fracao_pele
    escuro = np.full((10, 10, 3), (60, 80, 140), dtype=np.uint8)  # pele escura: Y ~96, fora da faixa de Cr
    assert _fracao_pele(escuro) == 1.0


def com_moldura(desenho):
    img = np.zeros((400, 400, 3), dtype=np.uint8)
    desenho(img)
    return img


def test_retangulo_de_celular_em_volta_do_rosto_e_moldura(motor):
    img = com_moldura(lambda i: cv2.rectangle(i, (130, 80), (270, 330), (255, 255, 255), 3))
    assert motor._tem_moldura_de_celular(img, (150, 150, 100, 100)) is True


def test_elipse_em_volta_do_rosto_nao_e_moldura(motor):
    img = com_moldura(lambda i: cv2.ellipse(i, (200, 200), (70, 125), 0, 0, 360, (255, 255, 255), 3))
    assert motor._tem_moldura_de_celular(img, (150, 150, 100, 100)) is False


def test_sem_nenhum_detector_a_deteccao_fica_indisponivel():
    motor = BiometricEngine(yunet_path="/nao/existe.onnx", cascade_path="/nao/existe.xml")
    assert motor.deteccao_disponivel is False
