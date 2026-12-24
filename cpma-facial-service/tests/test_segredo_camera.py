"""B79: so o totem le a webcam; uma pagina qualquer aberta no PC nao."""
import os
import stat

import pytest
from fastapi.testclient import TestClient

from app import segredo
from app.main import app, obter_camera


class CameraFalsa:
    def capture_snapshot(self):
        return {"success": True, "rawBase64": "FOTO-DA-WEBCAM"}

    def release_device(self):
        pass


@pytest.fixture
def sem_cabecalho():
    app.dependency_overrides[obter_camera] = lambda: CameraFalsa()
    yield TestClient(app)
    app.dependency_overrides.clear()


@pytest.mark.parametrize("metodo,rota", [("get", "/camera/capture"), ("get", "/camera/stream")])
def test_camera_sem_o_segredo_e_403(sem_cabecalho, metodo, rota):
    assert getattr(sem_cabecalho, metodo)(rota).status_code == 403
    assert getattr(sem_cabecalho, metodo)(rota, headers={segredo.CABECALHO: "chute"}).status_code == 403


def test_camera_com_o_segredo_do_arquivo_responde(sem_cabecalho):
    segredo.obter_segredo()  # o servico grava o arquivo ao subir
    lido = segredo.caminho().read_text()
    r = sem_cabecalho.get("/camera/capture", headers={segredo.CABECALHO: lido})
    assert (r.status_code, r.json()["rawBase64"]) == (200, "FOTO-DA-WEBCAM")


def test_arquivo_do_segredo_so_o_dono_le():
    segredo.obter_segredo()
    if os.name == "posix":
        assert stat.S_IMODE(segredo.caminho().stat().st_mode) == 0o600


def test_health_continua_aberto(sem_cabecalho):
    assert sem_cabecalho.get("/health").status_code == 200


@pytest.mark.parametrize("origem", ["https://pagina-qualquer.example", "http://localhost:3000"])
def test_cors_nao_libera_outra_origem(sem_cabecalho, origem):
    r = sem_cabecalho.get("/health", headers={"Origin": origem})
    assert r.headers.get("access-control-allow-origin") is None


@pytest.mark.parametrize("origem", ["null", "http://localhost:3001", "http://127.0.0.1:3001"])
def test_cors_libera_o_totem(sem_cabecalho, origem):
    r = sem_cabecalho.options("/camera/capture", headers={
        "Origin": origem, "Access-Control-Request-Method": "GET", "Access-Control-Request-Headers": segredo.CABECALHO})
    assert r.status_code == 200
    assert r.headers.get("access-control-allow-origin") == origem
    assert r.headers.get("access-control-allow-credentials") is None


def test_caminho_do_segredo_vem_da_variavel_ou_da_pasta_temporaria(monkeypatch, tmp_path):
    import tempfile
    from pathlib import Path
    monkeypatch.setenv("CPMA_FACIAL_SEGREDO_ARQUIVO", str(tmp_path / "outro.txt"))
    assert segredo.caminho() == tmp_path / "outro.txt"
    monkeypatch.delenv("CPMA_FACIAL_SEGREDO_ARQUIVO")
    assert segredo.caminho() == Path(tempfile.gettempdir()) / "cpma-segredo-camera.txt"
