package br.gov.sp.cpma;

import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.service.BiometriaClientService;
import br.gov.sp.cpma.domain.service.BiometriaClientService.RostoNaFoto;
import br.gov.sp.cpma.domain.service.FotoDoApenado;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** B46: a foto do cadastro e conferida antes de gravar. */
class FotoDoApenadoTest {

    private final BiometriaClientService biometria = mock(BiometriaClientService.class);
    private final FotoDoApenado foto = new FotoDoApenado(biometria);

    @Test
    @DisplayName("Foto com rosto passa sem aviso")
    void comRosto() {
        when(biometria.verificarRosto("f")).thenReturn(RostoNaFoto.COM_ROSTO);
        assertNull(foto.conferir("f"));
    }

    @Test
    @DisplayName("Foto sem rosto e recusada com 422 PHOTO_NO_FACE")
    void semRosto() {
        when(biometria.verificarRosto("f")).thenReturn(RostoNaFoto.SEM_ROSTO);
        DomainException ex = assertThrows(DomainException.class, () -> foto.conferir("f"));
        assertEquals("PHOTO_NO_FACE", ex.getCode());
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatus());
    }

    @Test
    @DisplayName("Arquivo que nao e imagem e recusado com 422 PHOTO_INVALID")
    void ilegivel() {
        when(biometria.verificarRosto("f")).thenReturn(RostoNaFoto.ILEGIVEL);
        assertEquals("PHOTO_INVALID", assertThrows(DomainException.class, () -> foto.conferir("f")).getCode());
    }

    @Test
    @DisplayName("Servico facial fora do ar: grava e avisa")
    void servicoFora() {
        when(biometria.verificarRosto("f")).thenReturn(RostoNaFoto.NAO_VERIFICADO);
        assertNotNull(foto.conferir("f"));
    }

    @Test
    @DisplayName("Foto grande demais e recusada sem chamar o servico facial")
    void grandeDemais() {
        String enorme = "A".repeat(FotoDoApenado.TAMANHO_MAXIMO + 1);
        DomainException ex = assertThrows(DomainException.class, () -> foto.conferir(enorme));
        assertEquals("PHOTO_TOO_LARGE", ex.getCode());
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatus());
        verifyNoInteractions(biometria);
    }

    @Test
    @DisplayName("Foto exatamente no tamanho maximo ainda passa")
    void noLimite() {
        String limite = "A".repeat(FotoDoApenado.TAMANHO_MAXIMO);
        when(biometria.verificarRosto(limite)).thenReturn(RostoNaFoto.COM_ROSTO);
        assertNull(foto.conferir(limite));
    }
}
