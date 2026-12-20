package br.gov.sp.cpma.domain.repository;

import br.gov.sp.cpma.domain.entity.LogAcessoApenado;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface LogAcessoApenadoRepository extends JpaRepository<LogAcessoApenado, Long> {

    List<LogAcessoApenado> findTop50ByOrderByDataHoraDesc();

    List<LogAcessoApenado> findAllByOrderByDataHoraDesc();

    List<LogAcessoApenado> findBySucessoOrderByDataHoraDesc(boolean sucesso);

    List<LogAcessoApenado> findByUsuarioIdUsuarioOrderByDataHoraDesc(Long idUsuario);

    /** O registro de acesso continua na auditoria depois que o apenado e os codigos dele sao excluidos. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE LogAcessoApenado l SET l.usuario = null, l.codigoAcesso = null WHERE l.usuario.idUsuario = :idUsuario "
            + "OR l.codigoAcesso IN (SELECT c FROM CodigoAcessoApenado c WHERE c.usuario.idUsuario = :idUsuario)")
    void desvincularDoUsuario(@Param("idUsuario") Long idUsuario);
}
