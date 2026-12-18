package br.gov.sp.cpma.api.security;

/** Caminho da requisicao sem o context path da API, para os filtros compararem rotas. */
final class RotaApi {

    private static final String PREFIXO = "/api/v1";

    private RotaApi() {
    }

    static String semPrefixo(String path) {
        return path.startsWith(PREFIXO) ? path.substring(PREFIXO.length()) : path;
    }
}
