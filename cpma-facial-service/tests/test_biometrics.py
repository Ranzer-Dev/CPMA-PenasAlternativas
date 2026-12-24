import pytest
import numpy as np
import cv2
import base64
import io
from fastapi.testclient import TestClient
from app.main import app
from app.biometrics import BiometricEngine

client = TestClient(app)

def create_synthetic_face_image_base64() -> str:
    img = np.ones((200, 200, 3), dtype=np.uint8) * 128
    cv2.circle(img, (100, 100), 50, (200, 200, 200), -1)
    cv2.circle(img, (80, 85), 8, (50, 50, 50), -1)
    cv2.circle(img, (120, 85), 8, (50, 50, 50), -1)
    cv2.line(img, (100, 95), (100, 115), (50, 50, 50), 2)
    cv2.ellipse(img, (100, 125), (20, 10), 0, 0, 180, (50, 50, 50), 2)
    
    _, buffer = cv2.imencode(".jpg", img)
    return base64.b64encode(buffer).decode("utf-8")

def test_health_check():
    response = client.get("/health")
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "ok"
    assert data["service"] == "cpma-facial-service"

def test_detect_faces_missing_input():
    response = client.post("/detect", data={})
    assert response.status_code == 422

def test_detect_faces_with_base64():
    img_b64 = create_synthetic_face_image_base64()
    response = client.post("/detect", data={"base64_image": img_b64})
    assert response.status_code == 200
    data = response.json()
    assert "faceDetected" in data
    assert "count" in data
    assert "boundingBoxes" in data

def test_detect_faces_with_file_upload():
    img_b64 = create_synthetic_face_image_base64()
    img_bytes = base64.b64decode(img_b64)
    file_tuple = ("face.jpg", io.BytesIO(img_bytes), "image/jpeg")
    
    response = client.post("/detect", files={"file": file_tuple})
    assert response.status_code == 200
    data = response.json()
    assert "faceDetected" in data

def test_detect_faces_invalid_base64():
    response = client.post("/detect", data={"base64_image": "invalid_base64_payload!!!"})
    assert response.status_code == 400

def test_compare_faces_identical_images():
    # Com OpenCV 4 o Haar cascade aceita o desenho como rosto; imagens identicas dao confianca 1.
    # (Com OpenCV 5 o cascade nao existe e nada e detectado: por isso requirements fixa opencv < 5.)
    img_b64 = create_synthetic_face_image_base64()
    response = client.post("/compare", json={"imageA": img_b64, "imageB": img_b64, "threshold": 0.50})
    assert response.status_code == 200
    data = response.json()
    assert data["match"] is True
    assert data["confidence"] == 1.0


def test_compare_faces_invalid_image():
    payload = {
        "imageA": "invalid_base64",
        "imageB": create_synthetic_face_image_base64(),
        "threshold": 0.50
    }
    response = client.post("/compare", json=payload)
    assert response.status_code == 400

def test_compare_faces_threshold_boundary():
    img_b64 = create_synthetic_face_image_base64()
    payload = {
        "imageA": img_b64,
        "imageB": img_b64,
        "threshold": 0.999
    }
    response = client.post("/compare", json=payload)
    assert response.status_code == 200
    data = response.json()
    # B98 (L12-13): o nome promete a fronteira; antes so conferia o eco do limiar
    assert data["threshold"] == 0.999
    assert data["confidence"] == 1.0 and data["match"] is True

def test_biometric_engine_direct():
    engine = BiometricEngine()
    img_b64 = create_synthetic_face_image_base64()
    decoded = engine.decode_image_from_base64(img_b64)
    assert decoded is not None
    assert decoded.shape[0] > 0
    assert decoded.shape[1] > 0

def test_anti_spoofing_phone_bezel():
    engine = BiometricEngine()
    img = np.ones((400, 400, 3), dtype=np.uint8) * 40
    cv2.rectangle(img, (100, 50), (300, 350), (255, 255, 255), 4)
    cv2.rectangle(img, (105, 55), (295, 345), (10, 10, 10), -1)
    cv2.circle(img, (200, 200), 60, (200, 180, 150), -1)
    is_live, reason, conf = engine.check_anti_spoofing(img, (140, 140, 120, 120))
    assert is_live is False
    assert reason == "MOLDURA_DE_DISPOSITIVO_DETECTADA"
