package br.gov.sp.cpma.domain.repository;

import br.gov.sp.cpma.domain.entity.RegistroDeTrabalho;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RegistroDeTrabalhoRepository extends JpaRepository<RegistroDeTrabalho, Long> {

    List<RegistroDeTrabalho> findByPena_IdPenaOrderByDataTrabalhoDesc(Long penaId);

    List<RegistroDeTrabalho> findByPena_IdPenaAndDataTrabalhoBetweenOrderByDataTrabalhoAsc(Long penaId, java.time.LocalDate inicio, java.time.LocalDate fim);

    List<RegistroDeTrabalho> findByPena_Usuario_IdUsuarioAndDataTrabalho(Long usuarioId, java.time.LocalDate dataTrabalho);

    @Query("SELECT MIN(r.dataTrabalho) FROM RegistroDeTrabalho r WHERE r.pena.idPena = :penaId")
    Optional<java.time.LocalDate> primeiroDiaTrabalhado(@Param("penaId") Long penaId);

    @Query("SELECT COALESCE(SUM(r.minutosCumpridos), 0) FROM RegistroDeTrabalho r WHERE r.pena.idPena = :penaId")
    long somarMinutosCumpridosPorPena(@Param("penaId") Long penaId);

    /** Trava o registro ate o fim da transacao: de duas exclusoes simultaneas, a segunda nao o encontra mais. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RegistroDeTrabalho r WHERE r.idRegistro = :id")
    Optional<RegistroDeTrabalho> findByIdWithLock(@Param("id") Long id);

    boolean existsByPena_IdPena(Long penaId);

    boolean existsByPena_Usuario_IdUsuario(Long usuarioId);
}
