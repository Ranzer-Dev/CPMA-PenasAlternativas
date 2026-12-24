package br.gov.sp.cpma.domain.util;

/**
 * Regra de validade do CPF (digitos verificadores da Receita Federal).
 * Os casos de referencia estao em contracts/cpf-casos.json, compartilhado
 * com o painel do Delegado.
 */
public final class Cpf {

    private static final int TAMANHO = 11;

    private Cpf() {
    }

    /** Forma em que o CPF e gravado e comparado: so os numeros, sem a pontuacao. */
    public static String soDigitos(String cpf) {
        return cpf.replaceAll("\\D", "");
    }

    /** Valido quando, ignorada a pontuacao, tem 11 digitos que nao sao todos iguais e os 2 verificadores conferem. */
    public static boolean isValido(String cpf) {
        if (cpf == null) {
            return false;
        }
        String digitos = soDigitos(cpf);
        if (digitos.length() != TAMANHO || digitos.chars().distinct().count() == 1) {
            return false;
        }
        return digitoVerificador(digitos, 9) == digitos.charAt(9) - '0'
                && digitoVerificador(digitos, 10) == digitos.charAt(10) - '0';
    }

    /** Digito na posicao {@code quantidade}, calculado sobre os {@code quantidade} digitos anteriores. */
    private static int digitoVerificador(String digitos, int quantidade) {
        int soma = 0;
        for (int i = 0; i < quantidade; i++) {
            soma += (digitos.charAt(i) - '0') * (quantidade + 1 - i);
        }
        return soma * 10 % 11 % 10;
    }
}
