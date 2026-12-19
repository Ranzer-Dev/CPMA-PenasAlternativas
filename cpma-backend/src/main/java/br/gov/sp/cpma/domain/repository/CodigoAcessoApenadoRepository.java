package br.gov.sp.cpma.domain.repository;

import br.gov.sp.cpma.domain.entity.CodigoAcessoApenado;
import br.gov.sp.cpma.domain.entity.StatusCodigoAcesso;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface CodigoAcessoApenadoRepository extends JpaRepository<CodigoAcessoApenado, Long> {

    Optional<CodigoAcessoApenado> findByCodigoAndStatus(String codigo, StatusCodigoAcesso status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM CodigoAcessoApenado c WHERE c.codigo = :codigo AND c.status = :status")
    Optional<CodigoAcessoApenado> findByCodigoAndStatusWithLock(@Param("codigo") String codigo, @Param("status") StatusCodigoAcesso status);

    Optional<CodigoAcessoApenado> findFirstByUsuarioIdUsuarioAndStatusOrderByDataGeracaoDesc(Long idUsuario, StatusCodigoAcesso status);

    void deleteByUsuario_IdUsuario(Long idUsuario);
}
