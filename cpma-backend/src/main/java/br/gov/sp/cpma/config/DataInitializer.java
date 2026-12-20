package br.gov.sp.cpma.config;

import br.gov.sp.cpma.domain.entity.TipoInstituicao;
import br.gov.sp.cpma.domain.repository.TipoInstituicaoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.List;

/** Tipos de instituicao iniciais. O primeiro administrador e criado na tela de primeiro acesso (AuthService). */
@Component
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final TipoInstituicaoRepository tipoInstituicaoRepository;

    public DataInitializer(TipoInstituicaoRepository tipoInstituicaoRepository) {
        this.tipoInstituicaoRepository = tipoInstituicaoRepository;
    }

    @Override
    public void run(String... args) {
        try {
            if (tipoInstituicaoRepository.count() == 0) {
                List<String> tiposPadrao = List.of(
                        "Filantrópica",
                        "Pública Municipal",
                        "ONG / Assistencial",
                        "Saúde / Hospitalar",
                        "Educacional"
                );
                for (String nomeTipo : tiposPadrao) {
                    TipoInstituicao t = new TipoInstituicao();
                    t.setTipo(nomeTipo);
                    tipoInstituicaoRepository.save(t);
                }
                log.info("Tipos de instituição padrão inicializados ({} registros).", tiposPadrao.size());
            }
        } catch (Exception e) {
            log.warn("Aviso ao inicializar dados padrão do banco: {}", e.getMessage());
        }
    }
}
