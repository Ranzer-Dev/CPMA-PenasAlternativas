package br.gov.sp.cpma.domain.repository;

import br.gov.sp.cpma.domain.entity.EventoAdministrativo;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface EventoAdministrativoRepository extends JpaRepository<EventoAdministrativo, Long> {

    /** Os mais recentes primeiro. */
    List<EventoAdministrativo> findAllByOrderByDataHoraDescIdEventoDesc(Pageable pagina);
}
