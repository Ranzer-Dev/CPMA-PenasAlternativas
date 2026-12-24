import os

from app.regras import LIMITE_PIXELS_DA_IMAGEM

# O OpenCV le esta variavel na primeira decodificacao; acima dela, recusa a imagem sem aloca-la (B80).
os.environ.setdefault("OPENCV_IO_MAX_IMAGE_PIXELS", str(LIMITE_PIXELS_DA_IMAGEM))
