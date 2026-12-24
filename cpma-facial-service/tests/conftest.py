import pytest

from app import segredo


@pytest.fixture(autouse=True)
def segredo_em_pasta_temporaria(tmp_path, monkeypatch):
    """Cada teste tem o seu arquivo de segredo (B79), longe do arquivo do servico de verdade."""
    monkeypatch.setenv("CPMA_FACIAL_SEGREDO_ARQUIVO", str(tmp_path / "segredo.txt"))
    segredo.obter_segredo.cache_clear()
    yield
    segredo.obter_segredo.cache_clear()
