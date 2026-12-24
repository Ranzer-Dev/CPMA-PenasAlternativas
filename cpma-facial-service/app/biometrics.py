import os
import threading
from dataclasses import dataclass
from typing import List, Optional, Tuple

import cv2
import numpy as np
import onnxruntime as ort

from app import regras

DADOS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "data")
MODELOS = os.path.join(DADOS, "models")


def _primeiro_existente(*caminhos: str) -> Optional[str]:
    return next((c for c in caminhos if os.path.exists(c)), None)


def _carregar(caminho: Optional[str], fabrica):
    if not caminho or not os.path.exists(caminho):
        return None
    try:
        return fabrica(caminho)
    except Exception:
        return None


class ModeloIndisponivel(Exception):
    """O FaceNet faltou ou falhou: sem ele nao ha como decidir identidade."""


@dataclass(frozen=True)
class ResultadoComparacao:
    match: bool
    confidence: float
    is_live: bool
    spoof_reason: Optional[str]


@dataclass(frozen=True)
class Analise:
    rostos: List[Tuple[int, int, int, int]]
    is_live: bool
    spoof_reason: Optional[str]


class BiometricEngine:
    def __init__(
        self,
        yunet_path: Optional[str] = None,
        facenet_path: Optional[str] = None,
        cascade_path: Optional[str] = None
    ):
        """Carrega o que existir; modelo ausente ou quebrado fica None e o motor cai no proximo recurso."""
        self.yunet_path = yunet_path or _primeiro_existente(os.path.join(MODELOS, "face_detection_yunet_2023mar.onnx"))
        self.facenet_path = facenet_path or _primeiro_existente(os.path.join(MODELOS, "faceNet.onnx"))
        self.cascade_path = cascade_path or _primeiro_existente(
            os.path.join(DADOS, "haarcascade_frontalface_alt.xml"),
            os.path.join(DADOS, "haarcascade_frontalface_default.xml"))
        self.detector_yunet = _carregar(self.yunet_path, lambda p: cv2.FaceDetectorYN.create(
            p, "", (640, 480), score_threshold=0.65, nms_threshold=0.3, top_k=5))
        self.face_cascade = _carregar(self.cascade_path, lambda p: cv2.CascadeClassifier(p))
        self.facenet_session = _carregar(self.facenet_path, lambda p: ort.InferenceSession(
            p, providers=["CPUExecutionProvider"]))
        self._trava_deteccao = threading.Lock()

    def decode_image_from_base64(self, base64_str: str) -> np.ndarray:
        return self.decode_image_from_bytes(regras.bytes_do_base64(base64_str.strip()))

    def decode_image_from_bytes(self, img_bytes: bytes) -> np.ndarray:
        """Imagem vazia, grande demais ou ilegivel e ValueError (400); a aceita sai com no maximo 1280 px de lado (B80)."""
        if not img_bytes:
            raise ValueError("Imagem vazia")
        if len(img_bytes) > regras.LIMITE_BYTES_DA_IMAGEM:
            raise ValueError("Imagem grande demais")
        dimensoes = regras.dimensoes_da_imagem(img_bytes)
        if dimensoes is None:
            raise ValueError("Formato de imagem nao aceito: use JPEG, PNG, WebP ou BMP")
        if not regras.pixels_aceitos(*dimensoes):
            raise ValueError("Imagem grande demais")
        try:
            img = cv2.imdecode(np.frombuffer(img_bytes, np.uint8), cv2.IMREAD_COLOR)
        except cv2.error as e:
            raise ValueError("Imagem ilegivel") from e
        if img is None:
            raise ValueError("Imagem ilegivel ou com pixels demais")
        return _reduzir(img)

    def detect_faces(self, img: np.ndarray) -> List[regras.Caixa]:
        """Rostos (x, y, w, h), maior primeiro: YuNet; sem YuNet ou sem rosto valido, Haar cascade.

        Uma deteccao por vez: duas no mesmo detector do OpenCV derrubam o processo inteiro.
        """
        with self._trava_deteccao:
            rostos = self._detectar_yunet(img)
            if rostos:
                return rostos
            return self._detectar_cascade(img)

    def _detectar_yunet(self, img: np.ndarray) -> List[regras.Caixa]:
        if self.detector_yunet is None:
            return []
        try:
            h, w = img.shape[:2]
            self.detector_yunet.setInputSize((w, h))
            _, faces = self.detector_yunet.detect(img)
        except Exception:
            return []
        if faces is None:
            return []
        aceitos = [f for f in faces if regras.rosto_yunet_aceito(int(f[2]), int(f[3]), float(f[-1]))]
        return regras.maiores_primeiro([tuple(int(v) for v in f[0:4]) for f in aceitos])

    def _detectar_cascade(self, img: np.ndarray) -> List[regras.Caixa]:
        if self.face_cascade is None:
            return []
        gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
        faces = self.face_cascade.detectMultiScale(gray, scaleFactor=1.08, minNeighbors=6, minSize=(80, 80))
        caixas = [(int(x), int(y), int(w), int(h)) for (x, y, w, h) in faces if regras.proporcao_de_rosto(int(w), int(h))]
        return regras.maiores_primeiro(caixas)

    def check_anti_spoofing(self, img: np.ndarray, bbox: regras.Caixa) -> Tuple[bool, str, float]:
        """Heuristicas de vivacidade: moldura de celular em volta, reflexo de tela e cor de pele no rosto."""
        h_img, w_img = img.shape[:2]
        y1, y2, x1, x2 = regras.recorte_com_margem(bbox, 0.08, h_img, w_img)
        rosto = img[y1:y2, x1:x2]
        if rosto.size == 0:
            return False, regras.ROSTO_INVALIDO, 0.0
        return regras.decidir_vivacidade(
            self._tem_moldura_de_celular(img, bbox), _fracao_reflexo(rosto), _fracao_pele(rosto))

    def _tem_moldura_de_celular(self, img: np.ndarray, bbox: regras.Caixa) -> bool:
        h_img, w_img = img.shape[:2]
        y1, y2, x1, x2 = regras.recorte_com_margem(bbox, 0.9, h_img, w_img)
        entorno = img[y1:y2, x1:x2]  # contem o rosto, que ja foi checado como nao vazio
        bordas = cv2.Canny(cv2.cvtColor(entorno, cv2.COLOR_BGR2GRAY), 40, 140)
        contornos, _ = cv2.findContours(bordas, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
        for cnt in contornos:
            poligono = cv2.approxPolyDP(cnt, 0.03 * cv2.arcLength(cnt, True), True)
            if len(poligono) == 4 and cv2.isContourConvex(poligono):
                _, _, bw, bh = cv2.boundingRect(poligono)
                if regras.parece_moldura_de_celular(bw, bh, bbox[2]):
                    return True
        return False

    def extract_face_crop(self, img: np.ndarray, bbox: regras.Caixa, size: Tuple[int, int] = (160, 160)) -> np.ndarray:
        y1, y2, x1, x2 = regras.recorte_com_margem(bbox, 0.08, *img.shape[:2])
        return cv2.resize(img[y1:y2, x1:x2], size, interpolation=cv2.INTER_AREA)

    def get_facenet_embedding(self, face_crop: np.ndarray) -> Optional[np.ndarray]:
        if self.facenet_session is None:
            return None
        try:
            rgb = cv2.cvtColor(cv2.resize(face_crop, (160, 160)), cv2.COLOR_BGR2RGB)
            tensor = np.expand_dims(regras.padronizar(rgb).astype(np.float32), axis=0)
            emb = self.facenet_session.run(["Bottleneck_BatchNorm"], {"image_input": tensor})[0][0]
            return regras.normalizar(emb)
        except Exception:
            return None

    def analisar(self, img: np.ndarray) -> Analise:
        """Rostos da imagem e vivacidade do maior; sem rosto, vivo e sem motivo."""
        rostos = self.detect_faces(img)
        if not rostos:
            return Analise(rostos, False, regras.SEM_ROSTO)
        vivo, motivo, _ = self.check_anti_spoofing(img, rostos[0])
        return Analise(rostos, vivo, motivo)

    def comparar(self, img_a: np.ndarray, img_b: np.ndarray, threshold: float) -> ResultadoComparacao:
        """Compara o rosto principal de A (a captura ao vivo) com o de B (a foto cadastrada).

        Sem rosto em A: nao confere e nao ha vivacidade a avaliar. A precisa estar vivo; B nao e avaliado.
        """
        rostos_a = self.detect_faces(img_a)
        if not rostos_a:
            return ResultadoComparacao(False, 0.0, False, regras.SEM_ROSTO)
        vivo, motivo, _ = self.check_anti_spoofing(img_a, rostos_a[0])
        rostos_b = self.detect_faces(img_b)
        if not rostos_b or not vivo:
            return ResultadoComparacao(False, 0.0, vivo, motivo)
        pontuacao = self._pontuar(self.extract_face_crop(img_a, rostos_a[0]), self.extract_face_crop(img_b, rostos_b[0]))
        return ResultadoComparacao(pontuacao >= threshold, pontuacao, vivo, motivo)

    @property
    def deteccao_disponivel(self) -> bool:
        """Ha ao menos um detector (YuNet ou Haar). Sem nenhum, "nenhum rosto" nao quer dizer nada."""
        return self.detector_yunet is not None or self.face_cascade is not None

    @property
    def reconhecimento_disponivel(self) -> bool:
        return self.facenet_session is not None

    def _pontuar(self, rosto_a: np.ndarray, rosto_b: np.ndarray) -> float:
        """Cosseno dos embeddings do FaceNet.

        Sem o modelo, ou com a inferencia falhando, recusa (ModeloIndisponivel). Antes caia na
        correlacao de histogramas, que deu confianca 1,0 para imagens totalmente diferentes (B21).
        """
        emb_a = self.get_facenet_embedding(rosto_a)
        emb_b = self.get_facenet_embedding(rosto_b)
        if emb_a is None or emb_b is None:
            raise ModeloIndisponivel("Modelo de reconhecimento facial indisponivel neste servico.")
        return regras.similaridade(emb_a, emb_b)


def _fracao_reflexo(rosto: np.ndarray) -> float:
    return regras.fracao_reflexo(cv2.cvtColor(rosto, cv2.COLOR_BGR2GRAY))


def _fracao_pele(rosto: np.ndarray) -> float:
    ycrcb = cv2.cvtColor(rosto, cv2.COLOR_BGR2YCrCb)
    return regras.fracao_pele(ycrcb[:, :, 1], ycrcb[:, :, 2])


def _reduzir(img: np.ndarray) -> np.ndarray:
    """Lado maior ate LADO_DE_TRABALHO, mantendo a proporcao: deteccao e recorte nao precisam de mais."""
    altura, largura = img.shape[:2]
    maior = max(altura, largura)
    if maior <= regras.LADO_DE_TRABALHO:
        return img
    escala = regras.LADO_DE_TRABALHO / maior
    return cv2.resize(img, (round(largura * escala), round(altura * escala)), interpolation=cv2.INTER_AREA)
