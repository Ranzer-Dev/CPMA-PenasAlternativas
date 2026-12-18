package br.gov.sp.cpma.api.security;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Lista de IPs liberados para o Totem (propriedade {@code cpma.totem.allowed-ips}).
 * Cada entrada, separada por virgula, pode ser: um IP exato, {@code *}, {@code localhost}
 * (127.0.0.1 e ::1), um prefixo terminado em {@code .*} ou uma faixa CIDR.
 *
 * <p>So enderecos IP literais entram numa faixa CIDR: nomes de host nunca sao resolvidos
 * por DNS, porque o IP pode vir do cabecalho X-Forwarded-For, controlado pelo cliente.
 */
public final class IpWhitelist {

    private static final Set<String> ENDERECOS_LOCALHOST = Set.of("127.0.0.1", "0:0:0:0:0:0:0:1", "::1");
    private static final Pattern IPV4 =
            Pattern.compile("^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$");
    // Comeca com digito hexadecimal ou ':' e tem ':' -> o JDK le como literal IPv6 e nunca consulta DNS.
    private static final Pattern IPV6 = Pattern.compile("^[0-9a-fA-F:][0-9a-fA-F:.]*$");

    private final List<String> entradas;

    public IpWhitelist(String lista) {
        this.entradas = lista == null ? List.of() : Arrays.stream(lista.split(","))
                .map(String::trim)
                .filter(e -> !e.isEmpty())
                .toList();
    }

    public boolean permite(String ip) {
        if (ip == null || ip.isBlank()) {
            return false;
        }
        return entradas.stream().anyMatch(entrada -> entradaLibera(entrada, ip));
    }

    private static boolean entradaLibera(String entrada, String ip) {
        if (entrada.equals("*") || entrada.equalsIgnoreCase(ip)) {
            return true;
        }
        if (entrada.equalsIgnoreCase("localhost")) {
            return ENDERECOS_LOCALHOST.contains(ip);
        }
        if (entrada.endsWith(".*")) {
            return ip.startsWith(entrada.substring(0, entrada.length() - 1));
        }
        return entrada.contains("/") && dentroDaFaixa(ip, entrada);
    }

    private static boolean dentroDaFaixa(String ip, String cidr) {
        String[] partes = cidr.split("/");
        if (partes.length != 2) {
            return false;
        }
        Optional<byte[]> endereco = enderecoLiteral(ip);
        Optional<byte[]> rede = enderecoLiteral(partes[0].trim());
        Optional<Integer> prefixo = inteiro(partes[1].trim());
        return endereco.isPresent() && rede.isPresent() && prefixo.isPresent()
                && mesmosBitsIniciais(endereco.get(), rede.get(), prefixo.get());
    }

    private static boolean mesmosBitsIniciais(byte[] endereco, byte[] rede, int bits) {
        if (endereco.length != rede.length || bits < 0 || bits > endereco.length * 8) {
            return false;
        }
        for (int i = 0; i < bits; i++) {
            if (bit(endereco, i) != bit(rede, i)) {
                return false;
            }
        }
        return true;
    }

    private static int bit(byte[] bytes, int indice) {
        return (bytes[indice / 8] >> (7 - indice % 8)) & 1;
    }

    private static Optional<byte[]> enderecoLiteral(String texto) {
        boolean literal = IPV4.matcher(texto).matches() || (texto.contains(":") && IPV6.matcher(texto).matches());
        if (!literal) {
            return Optional.empty();
        }
        try {
            return Optional.of(InetAddress.getByName(texto).getAddress());
        } catch (UnknownHostException e) {
            return Optional.empty();
        }
    }

    private static Optional<Integer> inteiro(String texto) {
        try {
            return Optional.of(Integer.parseInt(texto));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
