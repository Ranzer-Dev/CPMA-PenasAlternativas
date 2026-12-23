package br.gov.sp.cpma.domain.repository;

import br.gov.sp.cpma.domain.entity.LogAcessoApenado;
import br.gov.sp.cpma.domain.entity.MetodoAcesso;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface LogAcessoApenadoRepository extends JpaRepository<LogAcessoApenado, Long> {

    /**
     * Registros mais novos primeiro, ja filtrados e limitados no banco (B68). {@code padrao} e o termo em minusculas
     * entre {@code %}, com {@code !}, {@code %} e {@code _} escapados por {@code !}; {@code ""} nao filtra.
     * {@code metodos} sao os metodos cujo codigo contem o termo (o codigo e gravado pelo conversor).
     */
    @Query("SELECT l FROM LogAcessoApenado l LEFT JOIN FETCH l.usuario u "
            + "WHERE (:sucesso IS NULL OR l.sucesso = :sucesso) "
            + "AND (:padrao = '' OR lower(u.nome) LIKE :padrao ESCAPE '!' OR lower(u.cpf) LIKE :padrao ESCAPE '!' "
            + "OR lower(l.codigoTentado) LIKE :padrao ESCAPE '!' OR lower(l.mensagem) LIKE :padrao ESCAPE '!' "
            + "OR l.metodo IN :metodos) "
            + "ORDER BY l.dataHora DESC")
    List<LogAcessoApenado> buscar(@Param("sucesso") Boolean sucesso, @Param("padrao") String padrao,
                                  @Param("metodos") Collection<MetodoAcesso> metodos, Pageable pagina);

    long countBySucesso(Boolean sucesso);

    /** Falhas por rosto: metodo biometrico, ou mensagem que cita "biometric" ou "rosto" (B68, mesma regra da tela). */
    @Query("SELECT count(l) FROM LogAcessoApenado l WHERE l.sucesso = :falha "
            + "AND (l.metodo IN :biometricos OR lower(l.mensagem) LIKE '%biometric%' OR lower(l.mensagem) LIKE '%rosto%')")
    long contarFalhasBiometricas(@Param("falha") Boolean falha, @Param("biometricos") Collection<MetodoAcesso> biometricos);

    List<LogAcessoApenado> findByUsuarioIdUsuarioOrderByDataHoraDesc(Long idUsuario);

    /** O registro de acesso continua na auditoria depois que o apenado e os codigos dele sao excluidos. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE LogAcessoApenado l SET l.usuario = null, l.codigoAcesso = null WHERE l.usuario.idUsuario = :idUsuario "
            + "OR l.codigoAcesso IN (SELECT c FROM CodigoAcessoApenado c WHERE c.usuario.idUsuario = :idUsuario)")
    void desvincularDoUsuario(@Param("idUsuario") Long idUsuario);
}
