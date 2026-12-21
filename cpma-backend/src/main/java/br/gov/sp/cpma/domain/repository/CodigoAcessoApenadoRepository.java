package br.gov.sp.cpma.domain.repository;

import br.gov.sp.cpma.domain.entity.CodigoAcessoApenado;
import br.gov.sp.cpma.domain.entity.StatusCodigoAcesso;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface CodigoAcessoApenadoRepository extends JpaRepository<CodigoAcessoApenado, Long> {

    Optional<CodigoAcessoApenado> findByCodigoAndStatus(String codigo, StatusCodigoAcesso status);

    Optional<CodigoAcessoApenado> findFirstByUsuarioIdUsuarioAndStatusOrderByDataGeracaoDesc(Long idUsuario, StatusCodigoAcesso status);

    /** O codigo com o apenado ja carregado: a etapa 2 o usa fora de transacao, enquanto espera o servico facial. */
    @Query("SELECT c FROM CodigoAcessoApenado c JOIN FETCH c.usuario WHERE c.codigo = :codigo AND c.status = :status")
    Optional<CodigoAcessoApenado> findComApenado(@Param("codigo") String codigo, @Param("status") StatusCodigoAcesso status);

    boolean existsByCodigoAndStatus(String codigo, StatusCodigoAcesso status);

    /**
     * Gasta o codigo so se ele ainda estiver ATIVO. Devolve 0 quando outra etapa 2 ja o usou ou quando ele foi
     * cancelado nesse meio tempo: e isso que garante o uso unico, sem segurar trava durante a comparacao do rosto.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE CodigoAcessoApenado c SET c.status = :usado, c.dataUso = :agora WHERE c.idCodigoAcesso = :id AND c.status = :ativo")
    int consumir(@Param("id") Long id, @Param("agora") Instant agora,
                 @Param("usado") StatusCodigoAcesso usado, @Param("ativo") StatusCodigoAcesso ativo);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE CodigoAcessoApenado c SET c.status = :expirado WHERE c.status = :ativo AND c.dataExpiracao < :agora")
    int expirarVencidos(@Param("agora") Instant agora,
                        @Param("expirado") StatusCodigoAcesso expirado, @Param("ativo") StatusCodigoAcesso ativo);

    /** So mexe no que esta ATIVO: um codigo que uma etapa 2 acabou de usar continua USADO. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE CodigoAcessoApenado c SET c.status = :cancelado WHERE c.usuario.idUsuario = :idUsuario AND c.status = :ativo")
    int cancelarAtivos(@Param("idUsuario") Long idUsuario,
                       @Param("cancelado") StatusCodigoAcesso cancelado, @Param("ativo") StatusCodigoAcesso ativo);

    void deleteByUsuario_IdUsuario(Long idUsuario);
}
