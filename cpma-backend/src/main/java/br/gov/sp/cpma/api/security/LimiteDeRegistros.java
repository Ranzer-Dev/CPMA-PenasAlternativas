package br.gov.sp.cpma.api.security;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;

/**
 * Quantos registros de bloqueio cada origem grava por minuto (B71): um PC insistindo nao enche a tabela de
 * auditoria. A cota volta a cada minuto do relogio; no mesmo minuto, origens alem do teto nao gravam.
 */
public final class LimiteDeRegistros {

    private final Clock relogio;
    private final int porOrigem;
    private final int tetoDeOrigens;
    private final Map<String, Integer> contagem = new HashMap<>();
    private long minutoAtual = Long.MIN_VALUE;

    public LimiteDeRegistros(Clock relogio, int porOrigem, int tetoDeOrigens) {
        this.relogio = relogio;
        this.porOrigem = porOrigem;
        this.tetoDeOrigens = tetoDeOrigens;
    }

    public synchronized boolean podeRegistrar(String origem) {
        long minuto = Math.floorDiv(relogio.millis(), 60_000L);
        if (minuto != minutoAtual) {
            contagem.clear();
            minutoAtual = minuto;
        }
        if (!contagem.containsKey(origem) && contagem.size() >= tetoDeOrigens) {
            return false;
        }
        return contagem.merge(origem, 1, Integer::sum) <= porOrigem;
    }
}
