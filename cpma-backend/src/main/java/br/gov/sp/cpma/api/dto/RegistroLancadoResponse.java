package br.gov.sp.cpma.api.dto;

import br.gov.sp.cpma.domain.entity.RegistroDeTrabalho;

/** Resposta do lancamento: o registro gravado e, se o dia passou do limite, o aviso para o delegado. */
public class RegistroLancadoResponse extends RegistroTrabalhoResponse {

    private final String aviso;

    public RegistroLancadoResponse(RegistroDeTrabalho registro, String aviso) {
        super(registro);
        this.aviso = aviso;
    }

    /** Nulo quando nao ha o que avisar. */
    public String getAviso() { return aviso; }
}
