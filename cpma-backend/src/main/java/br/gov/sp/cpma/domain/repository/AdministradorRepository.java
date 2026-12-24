package br.gov.sp.cpma.domain.repository;

import br.gov.sp.cpma.domain.entity.Administrador;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface AdministradorRepository extends JpaRepository<Administrador, Long> {

    Optional<Administrador> findByCpf(String cpf);

    boolean existsByCpf(String cpf);

    /** A versao da sessao do administrador; vazio se ele foi removido (B16). */
    @Query("SELECT a.versaoSessao FROM Administrador a WHERE a.idAdmin = :id")
    Optional<Integer> versaoDaSessao(@Param("id") Long id);
}
