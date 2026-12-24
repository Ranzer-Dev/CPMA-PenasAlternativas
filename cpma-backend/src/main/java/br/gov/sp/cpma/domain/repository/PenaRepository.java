package br.gov.sp.cpma.domain.repository;

import br.gov.sp.cpma.domain.entity.Pena;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PenaRepository extends JpaRepository<Pena, Long> {

    List<Pena> findByUsuario_IdUsuarioOrderByDataInicioDescIdPenaDesc(Long usuarioId);

    Optional<Pena> findByChaveIdempotencia(UUID chaveIdempotencia);

    int countByUsuario_IdUsuario(Long usuarioId);

    boolean existsByInstituicaoPrincipal_IdInstituicao(Long instituicaoId);

    boolean existsByInstituicoesVinculadas_IdInstituicao(Long instituicaoId);
}
