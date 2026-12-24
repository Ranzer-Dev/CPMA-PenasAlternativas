from contextlib import asynccontextmanager
from functools import lru_cache
from typing import Optional

import uvicorn
from fastapi import Depends, FastAPI, File, Form, HTTPException, Request, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse, StreamingResponse

from app import segredo

from app.biometrics import BiometricEngine, ModeloIndisponivel
from app.camera import CameraDevice
from app.schemas import (BoundingBox, CompareFacesRequest, CompareFacesResponse, DetectFacesResponse,
                         VerificarRostoRequest, VerificarRostoResponse)


@asynccontextmanager
async def preparar(_: FastAPI):
    """Cria motor e camera antes do primeiro pedido: dois pedidos simultaneos nao criam dois de cada."""
    obter_motor()
    obter_camera()
    segredo.obter_segredo()  # grava o arquivo que o Electron do totem le (B79)
    yield


app = FastAPI(
    lifespan=preparar,
    title="CPMA Biometric Facial Service",
    description="Microservico local offline para deteccao e comparacao biometrica facial",
    version="1.0.0"
)

async def exigir_segredo_na_camera(request: Request, call_next):
    """/camera/* so com o segredo do arquivo no cabecalho (B79); o resto segue aberto em 127.0.0.1."""
    if request.url.path.startswith("/camera/") and not segredo.confere(request.headers.get(segredo.CABECALHO)):
        return JSONResponse(status_code=403, content={"detail": "Camera reservada ao totem."})
    return await call_next(request)


app.middleware("http")(exigir_segredo_na_camera)

# Registrado depois, fica por fora: responde o preflight e poe os cabecalhos ate no 403 acima.
# So a tela do totem: "null" e o file:// do Electron; as outras duas, o Vite em desenvolvimento (B79).
app.add_middleware(
    CORSMiddleware,
    allow_origins=["null", "http://localhost:3001", "http://127.0.0.1:3001"],
    allow_credentials=False,
    allow_methods=["GET", "POST"],
    allow_headers=["Content-Type", segredo.CABECALHO],
)


@lru_cache(maxsize=1)
def obter_motor() -> BiometricEngine:
    """Um motor por processo: carrega YuNet, Haar cascade e FaceNet na subida."""
    return BiometricEngine()


@lru_cache(maxsize=1)
def obter_camera() -> CameraDevice:
    return CameraDevice(obter_motor())


@app.get("/health")
def health_check(engine: BiometricEngine = Depends(obter_motor)):
    """200 enquanto o processo responde (a camera do totem depende so disso). Sem o modelo de
    reconhecimento o status e "degradado": o /compare recusa com 503."""
    reconhece = engine.reconhecimento_disponivel
    return {
        "status": "ok" if reconhece else "degradado",
        "service": "cpma-facial-service",
        "version": "1.0.0",
        "reconhecimento": reconhece,
    }


@app.get("/camera/stream")
def get_camera_stream(camera: CameraDevice = Depends(obter_camera)):
    return StreamingResponse(camera.mjpeg(), media_type="multipart/x-mixed-replace; boundary=frame")


@app.get("/camera/capture")
def capture_from_camera(camera: CameraDevice = Depends(obter_camera)):
    result = camera.capture_snapshot()
    if result is None:
        raise HTTPException(status_code=500, detail="Nao foi possivel acessar a webcam local.")
    return result


@app.post("/camera/release")
def release_camera(camera: CameraDevice = Depends(obter_camera)):
    camera.release_device()
    return {"status": "released"}


@app.post("/detect", response_model=DetectFacesResponse)
async def detect_faces(
    file: Optional[UploadFile] = File(None),
    base64_image: Optional[str] = Form(None),
    engine: BiometricEngine = Depends(obter_motor),
):
    if file is None and not base64_image:
        raise HTTPException(status_code=422, detail="Nenhuma imagem fornecida via arquivo ou base64.")
    try:
        if file is not None:
            img = engine.decode_image_from_bytes(await file.read())
        else:
            img = engine.decode_image_from_base64(base64_image)
        analise = engine.analisar(img)
    except ValueError as e:
        raise HTTPException(status_code=400, detail=str(e))
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Erro interno de processamento facial: {str(e)}")
    return DetectFacesResponse(
        faceDetected=len(analise.rostos) > 0,
        count=len(analise.rostos),
        boundingBoxes=[BoundingBox(x=x, y=y, width=w, height=h) for (x, y, w, h) in analise.rostos],
        isLive=analise.is_live,
        spoofReason=analise.spoof_reason
    )


@app.post("/verificar-rosto", response_model=VerificarRostoResponse)
def verificar_rosto(request: VerificarRostoRequest, engine: BiometricEngine = Depends(obter_motor)):
    """Quantos rostos a foto do cadastro tem. O backend chama antes de gravar a foto do apenado (B46)."""
    if not getattr(engine, "deteccao_disponivel", True):
        raise HTTPException(status_code=503, detail="Nenhum detector de rosto carregado.")
    try:
        analise = engine.analisar(engine.decode_image_from_base64(request.image))
    except ValueError as e:
        raise HTTPException(status_code=400, detail=str(e))
    return VerificarRostoResponse(rostos=len(analise.rostos))


@app.post("/compare", response_model=CompareFacesResponse)
def compare_faces(request: CompareFacesRequest, engine: BiometricEngine = Depends(obter_motor)):
    try:
        resultado = engine.comparar(
            engine.decode_image_from_base64(request.imageA),
            engine.decode_image_from_base64(request.imageB),
            request.threshold)
    except ValueError as e:
        raise HTTPException(status_code=400, detail=str(e))
    except ModeloIndisponivel as e:
        raise HTTPException(status_code=503, detail=f"Sem reconhecimento facial: {e}")
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Erro ao comparar faces: {str(e)}")
    return CompareFacesResponse(
        match=resultado.match,
        confidence=resultado.confidence,
        threshold=request.threshold,
        isLive=resultado.is_live,
        spoofReason=resultado.spoof_reason
    )


if __name__ == "__main__":
    uvicorn.run(app, host="127.0.0.1", port=8001, log_level="info")
