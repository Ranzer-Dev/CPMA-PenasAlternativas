package br.gov.sp.cpma.domain.service;

import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.service.BiometriaClientService.RostoNaFoto;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Confere a foto nova do apenado antes de gravar (B46): uma foto que nao e imagem, ou sem rosto, faria o apenado
 * ser recusado no totem todas as vezes, sem pista da causa. Chamada fora de transacao: espera o servico facial.
 */
@Service
public class FotoDoApenado {

    /** Em caracteres de base64, cerca de 2 MB de imagem. A webcam do painel gera bem menos que isso. */
    public static final int TAMANHO_MAXIMO = 3_000_000;

    private final BiometriaClientService biometria;

    public FotoDoApenado(BiometriaClientService biometria) {
        this.biometria = biometria;
    }

    /** Recusa a foto que nunca vai funcionar. Devolve um aviso quando gravou sem conseguir conferir; senao, null. */
    public String conferir(String foto) {
        if (foto.length() > TAMANHO_MAXIMO) {
            throw new DomainException("PHOTO_TOO_LARGE",
                    "A foto e grande demais (maximo de 2 MB). Use uma foto menor.", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        RostoNaFoto resultado = biometria.verificarRosto(foto);
        return switch (resultado) {
            case COM_ROSTO -> null;
            case SEM_ROSTO -> throw new DomainException("PHOTO_NO_FACE",
                    "Nenhum rosto encontrado na foto. Tire outra, de frente e com boa luz.", HttpStatus.UNPROCESSABLE_ENTITY);
            case ILEGIVEL -> throw new DomainException("PHOTO_INVALID",
                    "O arquivo enviado nao e uma imagem que o sistema consiga ler.", HttpStatus.UNPROCESSABLE_ENTITY);
            case NAO_VERIFICADO ->
                    "O servico facial nao respondeu: a foto foi salva sem conferir se ha um rosto. Confira no totem.";
        };
    }
}
