from typing import Optional
from pydantic import BaseModel, Field

class VerificarRostoRequest(BaseModel):
    image: str

class VerificarRostoResponse(BaseModel):
    rostos: int

class CompareFacesRequest(BaseModel):
    imageA: str
    imageB: str
    # Limiar de semelhanca para "mesma pessoa": 0 aceitaria qualquer rosto.
    threshold: float = Field(default=0.65, gt=0.0, le=1.0)

class CompareFacesResponse(BaseModel):
    match: bool
    confidence: float
    threshold: float
    isLive: Optional[bool] = True
    spoofReason: Optional[str] = None
