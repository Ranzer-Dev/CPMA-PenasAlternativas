package br.gov.sp.cpma.domain.repository;

import br.gov.sp.cpma.domain.entity.TipoInstituicao;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface TipoInstituicaoRepository extends JpaRepository<TipoInstituicao, Long> {

    Optional<TipoInstituicao> findByTipo(String tipo);

    /** {@code tipo} ja normalizado (sem espacos nas pontas, minusculo). */
    @Query("select count(t) > 0 from TipoInstituicao t where lower(trim(t.tipo)) = :tipo")
    boolean existeTipoNormalizado(@Param("tipo") String tipo);
}
