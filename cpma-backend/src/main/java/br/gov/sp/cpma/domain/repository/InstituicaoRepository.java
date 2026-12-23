package br.gov.sp.cpma.domain.repository;

import br.gov.sp.cpma.domain.entity.Instituicao;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InstituicaoRepository extends JpaRepository<Instituicao, Long> {

    List<Instituicao> findByOrderByNomeAsc();

    Optional<Instituicao> findByNome(String nome);

    /** Outra instituicao (id diferente) com nome e cidade iguais; os dois ja normalizados, cidade ausente como "". */
    @Query("select count(i) > 0 from Instituicao i where lower(trim(i.nome)) = :nome "
            + "and lower(trim(coalesce(i.cidade, ''))) = :cidade and i.idInstituicao <> :id")
    boolean existeOutraNaMesmaCidade(@Param("nome") String nome, @Param("cidade") String cidade, @Param("id") Long id);
}
