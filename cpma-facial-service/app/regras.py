"""Regras puras da biometria: sem camera, sem OpenCV e sem modelos. So numeros e numpy.

Cada limite numerico mora aqui, num lugar so, e e testado em tests/test_regras.py.
"""
import base64
import binascii
from typing import List, Optional, Tuple

import numpy as np

Caixa = Tuple[int, int, int, int]  # x, y, largura, altura

# Deteccao
LADO_MINIMO_YUNET = 60
SCORE_MINIMO_YUNET = 0.65
PROPORCAO_ROSTO_MIN = 0.75
PROPORCAO_ROSTO_MAX = 1.8

# Vivacidade (anti-spoofing)
REFLEXO_MAXIMO = 0.075
PELE_MINIMA = 0.25
PROPORCAO_CELULAR_MIN = 1.4
PROPORCAO_CELULAR_MAX = 2.45
LARGURA_CELULAR_MINIMA = 0.7  # fracao da largura do rosto

VIVO = "VIVACIDADE_CONFIRMADA"
MOLDURA = "MOLDURA_DE_DISPOSITIVO_DETECTADA"
REFLEXO = "REFLEXO_ESPECULAR_DE_TELA_DETECTADO"
PELE = "DISTRIBUICAO_DE_PELE_INCOMPATIVEL"
ROSTO_INVALIDO = "ROSTO_INVALIDO"
# Sem rosto nao ha o que dar por vivo (B80): antes vinha isLive true sem motivo.
SEM_ROSTO = "SEM_ROSTO"

# Limites da imagem recebida (B80). Os bytes sao conferidos antes de decodificar; os pixels, pelo OpenCV
# (OPENCV_IO_MAX_IMAGE_PIXELS, posto em app/__init__.py), que recusa ler o cabecalho de imagem maior: um PNG
# de poucos KiB pode descomprimir em gigabytes. A imagem aceita e reduzida para LADO_DE_TRABALHO no lado maior.
LIMITE_BYTES_DA_IMAGEM = 15 * 2**20
LIMITE_PIXELS_DA_IMAGEM = 40_000_000
LADO_DE_TRABALHO = 1280


def proporcao_de_rosto(largura: int, altura: int) -> bool:
    """Altura/largura compativel com um rosto (nem faixa deitada, nem tira em pe)."""
    if largura <= 0:
        return False
    return PROPORCAO_ROSTO_MIN <= altura / largura <= PROPORCAO_ROSTO_MAX


def rosto_yunet_aceito(largura: int, altura: int, score: float) -> bool:
    return (largura >= LADO_MINIMO_YUNET and altura >= LADO_MINIMO_YUNET
            and score >= SCORE_MINIMO_YUNET and proporcao_de_rosto(largura, altura))


def maiores_primeiro(caixas: List[Caixa]) -> List[Caixa]:
    return sorted(caixas, key=lambda c: c[2] * c[3], reverse=True)


def parece_moldura_de_celular(largura: int, altura: int, largura_rosto: int) -> bool:
    """Retangulo alongado como um celular e pelo menos quase tao largo quanto o rosto."""
    if largura <= 0 or altura <= 0:
        return False
    proporcao = max(largura, altura) / min(largura, altura)
    return (PROPORCAO_CELULAR_MIN <= proporcao <= PROPORCAO_CELULAR_MAX
            and largura >= largura_rosto * LARGURA_CELULAR_MINIMA)


PELE_CR = (128, 178)
PELE_CB = (70, 135)
BRILHO_DE_REFLEXO = 252


def fracao_reflexo(cinza: np.ndarray) -> float:
    """Fracao de pixels quase brancos: tela de celular ou monitor reflete a luz."""
    return float(np.sum(cinza >= BRILHO_DE_REFLEXO)) / float(cinza.size)


def fracao_pele(cr: np.ndarray, cb: np.ndarray) -> float:
    """Fracao de pixels com crominancia (Cr, Cb) de pele humana."""
    pele = (cr >= PELE_CR[0]) & (cr <= PELE_CR[1]) & (cb >= PELE_CB[0]) & (cb <= PELE_CB[1])
    return float(np.sum(pele)) / float(cr.size)


def decidir_vivacidade(moldura_detectada: bool, fracao_reflexo: float, fracao_pele: float) -> Tuple[bool, str, float]:
    """(vivo, motivo, confianca). Ordem das checagens: moldura, reflexo de tela, pele."""
    if moldura_detectada:
        return False, MOLDURA, 0.15
    if fracao_reflexo > REFLEXO_MAXIMO:
        return False, REFLEXO, 0.25
    if fracao_pele < PELE_MINIMA:
        return False, PELE, 0.35
    confianca = min(1.0, 0.5 + fracao_pele * 0.5 - fracao_reflexo * 2.0)
    return True, VIVO, round(confianca, 4)


def recorte_com_margem(caixa: Caixa, margem: float, altura_img: int, largura_img: int) -> Tuple[int, int, int, int]:
    """(y1, y2, x1, x2) da caixa ampliada pela margem (fracao do lado), presa aos limites da imagem."""
    x, y, w, h = caixa
    my, mx = int(h * margem), int(w * margem)
    return max(0, y - my), min(altura_img, y + h + my), max(0, x - mx), min(largura_img, x + w + mx)


def padronizar(rgb: np.ndarray) -> np.ndarray:
    """Padronizacao por imagem (media 0, desvio 1) usada pelo FaceNet; desvio minimo evita divisao por zero."""
    desvio = np.maximum(np.std(rgb), 1.0 / np.sqrt(rgb.size))
    return (rgb - np.mean(rgb)) / desvio


def normalizar(vetor: np.ndarray) -> np.ndarray:
    norma = np.linalg.norm(vetor)
    return vetor / norma if norma > 0 else vetor


def similaridade(a: np.ndarray, b: np.ndarray) -> float:
    """Cosseno entre embeddings ja normalizados, preso a [0, 1] e com 4 casas."""
    return round(max(0.0, min(1.0, float(np.dot(a, b)))), 4)


def bytes_do_base64(texto: str) -> bytes:
    """Aceita base64 puro ou data URI ("data:image/jpeg;base64,...")."""
    if "," in texto:
        texto = texto.split(",", 1)[1]
    try:
        return base64.b64decode(texto)
    except binascii.Error as e:
        raise ValueError(f"Base64 invalido: {e}") from e


def pixels_aceitos(largura: int, altura: int) -> bool:
    return 0 < largura and 0 < altura and largura * altura <= LIMITE_PIXELS_DA_IMAGEM


def dimensoes_da_imagem(dados: bytes) -> Optional[Tuple[int, int]]:
    """(largura, altura) lidas do cabecalho de JPEG, PNG, WebP ou BMP, sem decodificar (B80); None se nao reconhece."""
    try:
        if dados.startswith(b"\x89PNG\r\n\x1a\n") and dados[12:16] == b"IHDR":
            return int.from_bytes(dados[16:20], "big"), int.from_bytes(dados[20:24], "big")
        if dados.startswith(b"\xff\xd8"):
            return _dimensoes_jpeg(dados)
        if dados.startswith(b"RIFF") and dados[8:12] == b"WEBP":
            return _dimensoes_webp(dados)
        if dados.startswith(b"BM") and len(dados) >= 26:
            # altura negativa = BMP de cima para baixo; largura negativa nao existe (vira enorme e e recusada)
            return int.from_bytes(dados[18:22], "little"), abs(int.from_bytes(dados[22:26], "little", signed=True))
    except IndexError:
        return None
    return None


# Marcadores SOF do JPEG (inicio do quadro, com altura e largura); C4, C8 e CC nao sao SOF.
_SOF = {0xC0, 0xC1, 0xC2, 0xC3, 0xC5, 0xC6, 0xC7, 0xC9, 0xCA, 0xCB, 0xCD, 0xCE, 0xCF}


def _dimensoes_jpeg(dados: bytes) -> Optional[Tuple[int, int]]:
    # 9 bytes a partir do marcador: o bastante para o SOF (FF, marcador, tamanho, precisao, altura, largura)
    i = 2
    while i + 9 <= len(dados):
        if dados[i] != 0xFF:
            return None
        marcador = dados[i + 1]
        if marcador == 0xFF:  # preenchimento
            i += 1
            continue
        if marcador in (0x01, *range(0xD0, 0xD9)):  # sem tamanho
            i += 2
            continue
        tamanho = int.from_bytes(dados[i + 2:i + 4], "big")
        if marcador in _SOF:
            return int.from_bytes(dados[i + 7:i + 9], "big"), int.from_bytes(dados[i + 5:i + 7], "big")
        i += 2 + tamanho
    return None


def _dimensoes_webp(dados: bytes) -> Optional[Tuple[int, int]]:
    trecho = dados[12:16]
    if trecho == b"VP8 " and len(dados) >= 30:
        return int.from_bytes(dados[26:28], "little") & 0x3FFF, int.from_bytes(dados[28:30], "little") & 0x3FFF
    if trecho == b"VP8L" and len(dados) >= 25:
        bits = int.from_bytes(dados[21:25], "little")
        return (bits & 0x3FFF) + 1, ((bits >> 14) & 0x3FFF) + 1
    if trecho == b"VP8X" and len(dados) >= 30:
        return int.from_bytes(dados[24:27], "little") + 1, int.from_bytes(dados[27:30], "little") + 1
    return None
