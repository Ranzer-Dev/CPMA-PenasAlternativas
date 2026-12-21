package br.gov.sp.cpma.api.security;

import br.gov.sp.cpma.domain.entity.Pena;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.repository.AdministradorRepository;
import br.gov.sp.cpma.domain.repository.PenaRepository;
import br.gov.sp.cpma.domain.service.TokenService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

@Configuration
public class SecurityConfig {

    @Bean
    public FilterRegistrationBean<CorsFilter> corsFilterRegistration() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowCredentials(false);
        config.setAllowedOriginPatterns(List.of("*"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        config.setAllowedHeaders(List.of(
                "Authorization",
                "Content-Type",
                "X-Totem-Terminal-Key",
                "Accept",
                "Origin",
                "X-Requested-With"
        ));
        config.setExposedHeaders(List.of("Authorization"));
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);

        FilterRegistrationBean<CorsFilter> bean = new FilterRegistrationBean<>(new CorsFilter(source));
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return bean;
    }

    @Bean
    public FilterRegistrationBean<AdminAuthFilter> adminAuthFilterRegistration(
            TokenService tokenService,
            @Autowired(required = false) PenaRepository penaRepository,
            @Autowired(required = false) AdministradorRepository administradorRepository,
            @Value("${cpma.painel.allowed-ips:localhost}") String ipsDoPainel) {
        FilterRegistrationBean<AdminAuthFilter> registration = new FilterRegistrationBean<>(
                new AdminAuthFilter(tokenService, new PoliticaAcessoApenado(donoDaPena(penaRepository)), new IpWhitelist(ipsDoPainel),
                        versaoDaSessao(administradorRepository))
        );
        registration.addUrlPatterns(
                "/usuarios",
                "/usuarios/*",
                "/api/v1/usuarios",
                "/api/v1/usuarios/*",
                "/penas",
                "/penas/*",
                "/api/v1/penas",
                "/api/v1/penas/*",
                "/instituicoes",
                "/instituicoes/*",
                "/api/v1/instituicoes",
                "/api/v1/instituicoes/*",
                "/registros-trabalho",
                "/registros-trabalho/*",
                "/api/v1/registros-trabalho",
                "/api/v1/registros-trabalho/*",
                "/auditoria",
                "/auditoria/*",
                "/api/v1/auditoria",
                "/api/v1/auditoria/*",
                "/totem/codigo-temporario",
                "/api/v1/totem/codigo-temporario",
                "/totem/reconhecer",
                "/api/v1/totem/reconhecer"
        );
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 60);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<PainelNaRedeFilter> painelNaRedeFilterRegistration(
            @Value("${cpma.painel.allowed-ips:localhost}") String ipsDoPainel) {
        FilterRegistrationBean<PainelNaRedeFilter> registration =
                new FilterRegistrationBean<>(new PainelNaRedeFilter(new IpWhitelist(ipsDoPainel)));
        registration.addUrlPatterns("/auth/*", "/api/v1/auth/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 55);
        return registration;
    }

    /** Id do dono de cada pena. Sem repositorio (fatias de teste), nenhuma pena tem dono: nada e liberado. */
    /**
     * Sem repositorio so acontece nos testes de fatia do Spring (@WebMvcTest), que nao sobem o JPA: ali todo
     * administrador vale na versao 0. Com a aplicacao inteira, a versao vem do banco (B16).
     */
    private static Function<Long, Optional<Integer>> versaoDaSessao(AdministradorRepository administradorRepository) {
        if (administradorRepository == null) {
            return adminId -> Optional.of(0);
        }
        return administradorRepository::versaoDaSessao;
    }

    private static Function<Long, Optional<Long>> donoDaPena(PenaRepository penaRepository) {
        if (penaRepository == null) {
            return penaId -> Optional.empty();
        }
        return penaId -> penaRepository.findById(penaId)
                .map(Pena::getUsuario)
                .map(Usuario::getIdUsuario);
    }
}
