package br.gov.sp.cpma.domain.util;

import br.gov.sp.cpma.api.exception.DomainException;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Conta erros por chave (CPF, terminal) em memoria. Passou do maximo na janela, recusa ate ela terminar. */
public final class LimiteDeTentativas {

    private record Erros(int total, Instant desde) {
    }

    private final int maximo;
    private final Duration janela;
    private final Clock relogio;
    private final Map<String, Erros> porChave = new ConcurrentHashMap<>();

    public LimiteDeTentativas(int maximo, Duration janela, Clock relogio) {
        this.maximo = maximo;
        this.janela = janela;
        this.relogio = relogio;
    }

    /** @throws DomainException TOO_MANY_ATTEMPTS (429) se a chave ja errou o maximo na janela */
    public void exigirLivre(String chave) {
        Erros erros = porChave.get(chave);
        if (erros != null && !terminou(erros) && erros.total() >= maximo) {
            throw new DomainException("TOO_MANY_ATTEMPTS",
                    "Muitas tentativas erradas. Aguarde " + janela.toMinutes() + " minutos e tente de novo.",
                    HttpStatus.TOO_MANY_REQUESTS);
        }
    }

    public void registrarErro(String chave) {
        porChave.values().removeIf(this::terminou); // chaves inventadas nao se acumulam
        porChave.merge(chave, new Erros(1, relogio.instant()), (atual, novo) -> new Erros(atual.total() + 1, atual.desde()));
    }

    public void esquecer(String chave) {
        porChave.remove(chave);
    }

    private boolean terminou(Erros erros) {
        return !relogio.instant().isBefore(erros.desde().plus(janela));
    }
}
