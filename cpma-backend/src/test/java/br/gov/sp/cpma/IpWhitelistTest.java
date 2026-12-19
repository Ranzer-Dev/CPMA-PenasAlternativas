package br.gov.sp.cpma;

import br.gov.sp.cpma.api.security.IpWhitelist;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

public class IpWhitelistTest {

    @ParameterizedTest(name = "lista \"{0}\" e IP \"{1}\" -> {2}")
    @CsvSource(delimiter = ';', value = {
            // IP exato, coringa e varias entradas
            "127.0.0.1;                    127.0.0.1;        true",
            "*;                            8.8.8.8;          true",
            "' 127.0.0.1 , 10.0.0.0/8 ';   10.1.1.1;         true",
            "',,127.0.0.1';                127.0.0.1;        true",
            "127.0.0.1;                    127.0.0.2;        false",
            // apelido localhost
            "LOCALHOST;                    ::1;              true",
            "localhost;                    127.0.0.1;        true",
            "localhost;                    0:0:0:0:0:0:0:1;  true",
            "localhost;                    127.0.0.2;        false",
            // prefixo com .*
            "192.168.*;                    192.168.5.5;      true",
            "192.168.*;                    192.169.0.1;      false",
            // CIDR IPv4
            "10.0.0.0/8;                   10.255.1.2;       true",
            "10.0.0.0/8;                   11.0.0.1;         false",
            "172.16.0.0/12;                172.31.255.255;   true",
            "172.16.0.0/12;                172.32.0.1;       false",
            "192.168.10.0/24;              192.168.10.200;   true",
            "192.168.10.0/24;              192.168.1.155;    false",
            "0.0.0.0/0;                    8.8.8.8;          true",
            "10.0.0.5/32;                  10.0.0.5;         true",
            "10.0.0.5/32;                  10.0.0.6;         false",
            "0.0.0.0/1;                    127.255.255.255;  true",
            "0.0.0.0/1;                    128.0.0.1;        false",
            // CIDR IPv6 e familias diferentes
            "fe80::/10;                    fe80::1;          true",
            "fe80::/10;                    fec0::1;          false",
            "10.0.0.0/8;                   ::1;              false",
            "0.0.0.0/0;                    ::1;              false",
            // entradas invalidas nunca liberam
            "10.0.0.0/33;                  10.0.0.1;         false",
            "10.0.0.0/-1;                  10.0.0.1;         false",
            "0.0.0.0/24;                   10;               false",
            "10.0.0.0/x;                   10.0.0.1;         false",
            "10.0.0.0/8/8;                 10.0.0.1;         false",
            "'';                           127.0.0.1;        false",
            "127.0.0.1;                    '';               false"
    })
    void decideSeOIpEstaLiberado(String lista, String ip, boolean esperado) {
        assertEquals(esperado, new IpWhitelist(lista).permite(ip));
    }

    @Test
    @DisplayName("Lista ou IP nulos nunca liberam")
    void nuloNuncaLibera() {
        assertFalse(new IpWhitelist(null).permite("127.0.0.1"));
        assertFalse(new IpWhitelist("*").permite(null));
    }

    @Test
    @DisplayName("Nome de host nao e resolvido por DNS: so endereco IP literal entra numa faixa CIDR")
    void nomeDeHostNaoEResolvido() {
        // "localhost" resolveria para 127.0.0.1; vindo do X-Forwarded-For, um dominio do atacante
        // poderia resolver para uma faixa liberada.
        assertFalse(new IpWhitelist("127.0.0.0/8").permite("localhost"));
    }
}
