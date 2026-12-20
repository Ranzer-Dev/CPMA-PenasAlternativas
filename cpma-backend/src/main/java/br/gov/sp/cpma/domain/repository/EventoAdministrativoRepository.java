package br.gov.sp.cpma.domain.repository;

import br.gov.sp.cpma.domain.entity.EventoAdministrativo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface EventoAdministrativoRepository extends JpaRepository<EventoAdministrativo, Long> {
}
