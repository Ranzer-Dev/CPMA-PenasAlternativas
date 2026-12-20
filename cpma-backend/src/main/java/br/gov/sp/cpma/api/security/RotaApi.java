package br.gov.sp.cpma.api.security;

import jakarta.servlet.http.HttpServletRequest;

/** Caminho da requisicao sem o context path da API, para os filtros compararem rotas. */
final class RotaApi {

    private static final String PREFIXO = "/api/v1";

    private RotaApi() {
    }

    /**
     * O caminho que o servidor decodificou e normalizou, o mesmo que escolhe o controller. A URI crua pode ser
     * escrita de varias formas (%74otem, /totem;x=1) e enganaria a comparacao.
     */
    static String daRequisicao(HttpServletRequest request) {
        String pathInfo = request.getPathInfo();
        return semPrefixo(request.getServletPath() + (pathInfo != null ? pathInfo : ""));
    }

    static String semPrefixo(String path) {
        return path.startsWith(PREFIXO) ? path.substring(PREFIXO.length()) : path;
    }
}
