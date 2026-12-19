package br.gov.sp.cpma.api.security;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * O que a sessao do apenado no Totem (token APENADO_SESSION) pode ler: so os proprios dados,
 * so com GET, e so nas rotas listadas aqui (a rota inteira precisa casar).
 */
public final class PoliticaAcessoApenado {

    /** Rotas cujo numero e o id do proprio usuario. */
    private static final List<Pattern> ROTAS_DO_USUARIO = List.of(
            Pattern.compile("^/usuarios/(\\d+)$"),
            Pattern.compile("^/penas/usuario/(\\d+)$"));

    /** Rotas cujo numero e o id de uma pena, que precisa ser do usuario. */
    private static final List<Pattern> ROTAS_DA_PENA = List.of(
            Pattern.compile("^/penas/(\\d+)/resumo$"),
            Pattern.compile("^/registros-trabalho/pena/(\\d+)$"),
            Pattern.compile("^/registros-trabalho/pena/(\\d+)/resumo$"),
            Pattern.compile("^/registros-trabalho/pena/(\\d+)/mes/\\d+/\\d+$"));

    private final Function<Long, Optional<Long>> donoDaPena;

    /** @param donoDaPena id da pena -> id do usuario dono (vazio se a pena nao existe ou nao tem dono) */
    public PoliticaAcessoApenado(Function<Long, Optional<Long>> donoDaPena) {
        this.donoDaPena = donoDaPena;
    }

    public boolean permite(String metodo, String rota, Long usuarioId) {
        if (!"GET".equalsIgnoreCase(metodo) || usuarioId == null) {
            return false;
        }
        return idCapturado(ROTAS_DO_USUARIO, rota).filter(usuarioId::equals).isPresent()
                || idCapturado(ROTAS_DA_PENA, rota).flatMap(donoDaPena).filter(usuarioId::equals).isPresent();
    }

    private static Optional<Long> idCapturado(List<Pattern> rotas, String rota) {
        for (Pattern padrao : rotas) {
            Matcher m = padrao.matcher(rota);
            if (m.matches()) {
                return numero(m.group(1));
            }
        }
        return Optional.empty();
    }

    private static Optional<Long> numero(String texto) {
        try {
            return Optional.of(Long.parseLong(texto));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
