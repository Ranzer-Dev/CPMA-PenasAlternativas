"""Webcam local do Totem: o unico efeito colateral do servico. A analise facial vem do motor injetado."""
import base64
import threading
import time
from typing import Iterator, Optional, Tuple

import cv2

from app.biometrics import BiometricEngine

VERDE, VERMELHO, CINZA = (0, 220, 0), (0, 0, 235), (160, 160, 160)

# Idade maxima do quadro do video reaproveitado na captura. Mais velho que isso, ou depois
# de soltar a camera ou de uma leitura falhar, le um quadro novo: senao a foto podia ser
# da pessoa anterior (B22).
IDADE_MAXIMA_DO_QUADRO_S = 1.0


class CameraDevice:
    def __init__(self, engine: BiometricEngine, indice: int = 0):
        self.engine = engine
        self.indice = indice
        self.cap = None
        self.stream_lock = threading.Lock()
        self.last_clean_frame = None
        self.momento_do_quadro = 0.0

    def _open_device(self):
        if self.cap is None or not self.cap.isOpened():
            self.cap = cv2.VideoCapture(self.indice, cv2.CAP_DSHOW)
            if not self.cap.isOpened():
                self.cap = cv2.VideoCapture(self.indice)

    def _ler(self):
        self._open_device()
        if not self.cap.isOpened():
            return None
        ret, frame = self.cap.read()
        return frame if ret and frame is not None else None

    def release_device(self):
        with self.stream_lock:
            self.last_clean_frame = None
            if self.cap is not None:
                self.cap.release()
                self.cap = None

    def read_live_frame(self) -> Tuple[bool, Optional[bytes], int]:
        """Quadro JPEG com os rostos marcados; guarda a versao limpa para a proxima captura."""
        with self.stream_lock:
            frame = self._ler()
            if frame is None:
                self.last_clean_frame = None
                return False, None, 0
            self.last_clean_frame = frame.copy()
            self.momento_do_quadro = time.monotonic()
            analise = self.engine.analisar(frame)
            _marcar_rostos(frame, analise)
            _, buffer = cv2.imencode(".jpg", frame, [cv2.IMWRITE_JPEG_QUALITY, 80])
            return True, buffer.tobytes(), len(analise.rostos)

    def capture_snapshot(self) -> Optional[dict]:
        """Foto para o 2FA: o ultimo quadro do video, se for recente; senao um quadro novo."""
        with self.stream_lock:
            recente = (self.last_clean_frame is not None
                       and time.monotonic() - self.momento_do_quadro <= IDADE_MAXIMA_DO_QUADRO_S)
            frame = self.last_clean_frame.copy() if recente else self._ler()
            if frame is None:
                return None
            analise = self.engine.analisar(frame)
            _, buffer = cv2.imencode(".jpg", frame, [cv2.IMWRITE_JPEG_QUALITY, 92])
            raw_b64 = base64.b64encode(buffer).decode("utf-8")
            return {
                "success": True,
                "base64": f"data:image/jpeg;base64,{raw_b64}",
                "rawBase64": raw_b64,
                "faceDetected": len(analise.rostos) > 0,
                "count": len(analise.rostos),
                "isLive": analise.is_live,
                "spoofReason": analise.spoof_reason,
                "boundingBoxes": [{"x": x, "y": y, "width": w, "height": h} for (x, y, w, h) in analise.rostos],
            }

    def mjpeg(self) -> Iterator[bytes]:
        try:
            while True:
                success, frame_bytes, _ = self.read_live_frame()
                if not success:
                    time.sleep(0.05)
                    continue
                yield b"--frame\r\nContent-Type: image/jpeg\r\n\r\n" + frame_bytes + b"\r\n"
                time.sleep(0.033)
        finally:
            self.release_device()


def _marcar_rostos(frame, analise) -> None:
    for i, (x, y, w, h) in enumerate(analise.rostos):
        if i == 0:
            cor = VERDE if analise.is_live else VERMELHO
            rotulo = "Rosto Autentico" if analise.is_live else f"Alerta Spoofing: {analise.spoof_reason}"
            cv2.rectangle(frame, (x, y), (x + w, y + h), cor, 2)
            cv2.putText(frame, rotulo, (x, max(22, y - 8)), cv2.FONT_HERSHEY_SIMPLEX, 0.52, cor, 2)
        else:
            cv2.rectangle(frame, (x, y), (x + w, y + h), CINZA)
