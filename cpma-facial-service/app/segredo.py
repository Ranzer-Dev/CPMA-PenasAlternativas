"""Segredo das rotas da camera (B79).

O servico sorteia um segredo ao subir e o grava num arquivo que so o usuario do PC le. As rotas /camera/*
exigem esse segredo no cabecalho X-CPMA-Camera. Quem o poe e o processo principal do Electron do totem
(cpma-desktop-totem/electron/main.cjs), que le o arquivo; a tela nunca o ve. Uma pagina aberta no navegador
do mesmo PC nao le arquivo local, entao nao chega a webcam, nem com Origin "null" (o do totem em file://).
"""
import hmac
import os
import secrets
import tempfile
from functools import lru_cache
from pathlib import Path

CABECALHO = "X-CPMA-Camera"


def caminho() -> Path:
    """CPMA_FACIAL_SEGREDO_ARQUIVO, ou cpma-segredo-camera.txt na pasta temporaria do usuario."""
    return Path(os.environ.get("CPMA_FACIAL_SEGREDO_ARQUIVO") or Path(tempfile.gettempdir()) / "cpma-segredo-camera.txt")


@lru_cache(maxsize=1)
def obter_segredo() -> str:
    """Um segredo por processo, gravado no arquivo na primeira chamada (o servico chama na subida)."""
    segredo = secrets.token_urlsafe(32)
    arquivo = caminho()
    descritor = os.open(arquivo, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(descritor, "w", encoding="ascii") as saida:
        saida.write(segredo)
    os.chmod(arquivo, 0o600)
    return segredo


def confere(recebido) -> bool:
    """Comparacao em tempo constante; ausente nunca vale."""
    return bool(recebido) and hmac.compare_digest(recebido.encode(), obter_segredo().encode())
