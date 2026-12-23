package br.gov.sp.cpma.domain.repository;

import br.gov.sp.cpma.api.dto.UsuarioListaResponse;
import br.gov.sp.cpma.domain.entity.Usuario;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    /** Trava o apenado ate o fim da transacao: cadastros de pena dele acontecem um por vez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM Usuario u WHERE u.idUsuario = :id")
    Optional<Usuario> findByIdWithLock(@Param("id") Long id);

    /** A mesma trava, a partir da pena. Chame antes de ler a pena: o que ela tem so vale lido depois da trava. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM Usuario u WHERE u.idUsuario = (SELECT p.usuario.idUsuario FROM Pena p WHERE p.idPena = :penaId)")
    Optional<Usuario> findByPenaWithLock(@Param("penaId") Long penaId);

    /** A lista do painel, sem ler a foto do banco (B45). */
    @Query("SELECT new br.gov.sp.cpma.api.dto.UsuarioListaResponse(u.idUsuario, u.codigo, u.nome, u.cpf, u.dataNascimento, "
            + "u.endereco, u.bairro, u.cidade, u.cep, u.uf, u.nacionalidade, u.observacao, u.telefone, u.criadoEm, "
            + "CASE WHEN u.foto IS NOT NULL AND u.foto <> '' THEN true ELSE false END, u.versao) FROM Usuario u ORDER BY u.idUsuario")
    List<UsuarioListaResponse> listarSemFoto();

    /** Compare so com numeros (Cpf.soDigitos), como o CPF e gravado. O codigo nao identifica ninguem: pode se repetir. */
    boolean existsByCpf(String cpf);
}
