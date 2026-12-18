import base64

import numpy as np
import pytest

from app import regras


@pytest.mark.parametrize("largura, altura, esperado", [
    (100, 75, True),     # 0.75: limite inferior
    (100, 180, True),    # 1.8: limite superior
    (100, 74, False),
    (100, 181, False),
    (0, 100, False),
])
def test_proporcao_de_rosto(largura, altura, esperado):
    assert regras.proporcao_de_rosto(largura, altura) is esperado


@pytest.mark.parametrize("largura, altura, score, esperado", [
    (60, 60, 0.65, True),
    (59, 60, 0.9, False),
    (60, 59, 0.9, False),
    (60, 60, 0.6499, False),
    (60, 200, 0.9, False),   # proporcao fora
])
def test_rosto_yunet_aceito(largura, altura, score, esperado):
    assert regras.rosto_yunet_aceito(largura, altura, score) is esperado


def test_maiores_primeiro():
    assert regras.maiores_primeiro([(0, 0, 10, 10), (0, 0, 30, 30), (0, 0, 20, 20)]) == [
        (0, 0, 30, 30), (0, 0, 20, 20), (0, 0, 10, 10)]


@pytest.mark.parametrize("largura, altura, largura_rosto, esperado", [
    (100, 140, 100, True),   # 1.4 em pe
    (140, 100, 100, True),   # 1.4 deitado
    (100, 245, 100, True),   # 2.45
    (100, 139, 100, False),
    (100, 246, 100, False),
    (69, 140, 100, False),   # mais estreito que 70% do rosto
    (70, 140, 100, True),
    (0, 140, 100, False),
    (100, 0, 100, False),
])
def test_parece_moldura_de_celular(largura, altura, largura_rosto, esperado):
    assert regras.parece_moldura_de_celular(largura, altura, largura_rosto) is esperado


@pytest.mark.parametrize("moldura, reflexo, pele, esperado", [
    (True, 0.0, 1.0, (False, regras.MOLDURA, 0.15)),
    (False, 0.0751, 1.0, (False, regras.REFLEXO, 0.25)),
    (False, 0.0, 0.2499, (False, regras.PELE, 0.35)),
    (False, 0.075, 0.25, (True, regras.VIVO, 0.475)),     # bordas aceitas
    (False, 0.0, 1.0, (True, regras.VIVO, 1.0)),          # confianca presa em 1
    (False, 0.01, 0.6, (True, regras.VIVO, 0.78)),
])
def test_decidir_vivacidade(moldura, reflexo, pele, esperado):
    assert regras.decidir_vivacidade(moldura, reflexo, pele) == esperado


def test_moldura_tem_prioridade_sobre_reflexo_e_pele():
    assert regras.decidir_vivacidade(True, 0.9, 0.0)[1] == regras.MOLDURA
    assert regras.decidir_vivacidade(False, 0.9, 0.0)[1] == regras.REFLEXO


@pytest.mark.parametrize("caixa, margem, esperado", [
    ((100, 100, 50, 50), 0.08, (96, 154, 96, 154)),
    ((0, 0, 50, 50), 0.9, (0, 95, 0, 95)),          # preso em 0
    ((180, 180, 50, 50), 0.9, (135, 200, 135, 200)),  # preso no tamanho da imagem
])
def test_recorte_com_margem(caixa, margem, esperado):
    assert regras.recorte_com_margem(caixa, margem, 200, 200) == esperado


def test_padronizar_tem_media_zero_e_desvio_um():
    rgb = np.arange(48, dtype=np.float64).reshape(4, 4, 3)
    p = regras.padronizar(rgb)
    assert abs(float(np.mean(p))) < 1e-9
    assert abs(float(np.std(p)) - 1.0) < 1e-9


def test_padronizar_imagem_constante_nao_divide_por_zero():
    p = regras.padronizar(np.full((2, 2, 3), 7.0))
    assert np.all(p == 0)


def test_normalizar():
    assert np.allclose(regras.normalizar(np.array([3.0, 4.0])), [0.6, 0.8])
    assert np.array_equal(regras.normalizar(np.zeros(3)), np.zeros(3))


@pytest.mark.parametrize("a, b, esperado", [
    ([1.0, 0.0], [1.0, 0.0], 1.0),
    ([1.0, 0.0], [0.0, 1.0], 0.0),
    ([1.0, 0.0], [-1.0, 0.0], 0.0),          # negativo vira 0
    ([0.6, 0.8], [0.8, 0.6], 0.96),
    ([1.0, 0.0], [0.123456, 0.0], 0.1235),   # 4 casas
])
def test_similaridade(a, b, esperado):
    assert regras.similaridade(np.array(a), np.array(b)) == esperado


@pytest.mark.parametrize("correlacao, esperado", [(-0.4, 0.0), (0.123456, 0.1235), (1.0, 1.0)])
def test_pontuacao_histograma(correlacao, esperado):
    assert regras.pontuacao_histograma(correlacao) == esperado


def test_bytes_do_base64_aceita_puro_e_data_uri():
    texto = base64.b64encode(b"abc").decode()
    assert regras.bytes_do_base64(texto) == b"abc"
    assert regras.bytes_do_base64("data:image/jpeg;base64," + texto) == b"abc"


def test_bytes_do_base64_com_padding_errado_e_value_error():
    with pytest.raises(ValueError, match="Base64 invalido"):
        regras.bytes_do_base64("abc")


def test_bytes_do_base64_e_tolerante_a_caracteres_estranhos():
    # comportamento do b64decode padrao: descarta o que nao e base64 (quem recusa e a decodificacao da imagem)
    assert regras.bytes_do_base64("YW\nJj!") == b"abc"


@pytest.mark.parametrize("limiar, esperado", [(0.65, True), (1.0, True), (0.0, False), (-0.1, False), (1.01, False), (None, False)])
def test_limiar_valido(limiar, esperado):
    assert regras.limiar_valido(limiar) is esperado


def test_bordas_de_um_pixel():
    assert regras.proporcao_de_rosto(1, 1) is True
    assert regras.parece_moldura_de_celular(1, 2, 1) is True
    assert regras.parece_moldura_de_celular(2, 1, 1) is True


def test_padronizar_com_desvio_menor_que_o_minimo_usa_o_minimo():
    rgb = np.zeros(12)
    rgb[0] = 1.0  # desvio ~0.276, minimo 1/sqrt(12) ~0.289
    esperado = (rgb - rgb.mean()) / (1 / np.sqrt(12))
    assert np.allclose(regras.padronizar(rgb), esperado)


def test_normalizar_vetor_curto_tambem_vira_unitario():
    assert np.allclose(regras.normalizar(np.array([0.5, 0.0])), [1.0, 0.0])


def test_fracao_reflexo_conta_a_partir_de_252():
    cinza = np.array([[251, 252], [255, 0]], dtype=np.uint8)
    assert regras.fracao_reflexo(cinza) == 0.5


@pytest.mark.parametrize("cr, cb, pele", [
    (128, 70, True), (178, 135, True),
    (127, 100, False), (179, 100, False),
    (150, 69, False), (150, 136, False),
])
def test_fracao_pele_nas_bordas_da_faixa(cr, cb, pele):
    assert regras.fracao_pele(np.array([[cr]]), np.array([[cb]])) == (1.0 if pele else 0.0)


def test_fracao_pele_em_regiao_retangular():
    cr = np.array([[150, 150, 0]])
    cb = np.array([[100, 100, 100]])
    assert regras.fracao_pele(cr, cb) == pytest.approx(2 / 3)
