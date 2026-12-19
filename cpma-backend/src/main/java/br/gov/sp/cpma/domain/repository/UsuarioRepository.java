package br.gov.sp.cpma.domain.repository;

import br.gov.sp.cpma.domain.entity.Usuario;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    Optional<Usuario> findByCodigo(String codigo);

    /** Trava o apenado ate o fim da transacao: cadastros de pena dele acontecem um por vez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM Usuario u WHERE u.idUsuario = :id")
    Optional<Usuario> findByIdWithLock(@Param("id") Long id);

    boolean existsByCpf(String cpf);

    boolean existsByCodigo(String codigo);
}
