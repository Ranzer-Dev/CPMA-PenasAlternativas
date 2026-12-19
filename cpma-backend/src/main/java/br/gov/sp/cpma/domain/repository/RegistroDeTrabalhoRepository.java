package br.gov.sp.cpma.domain.repository;

import br.gov.sp.cpma.domain.entity.RegistroDeTrabalho;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RegistroDeTrabalhoRepository extends JpaRepository<RegistroDeTrabalho, Long> {

    List<RegistroDeTrabalho> findByPena_IdPenaOrderByDataTrabalhoDesc(Long penaId);

    List<RegistroDeTrabalho> findByPena_IdPenaAndDataTrabalhoBetweenOrderByDataTrabalhoAsc(Long penaId, java.time.LocalDate inicio, java.time.LocalDate fim);

    List<RegistroDeTrabalho> findByPena_IdPenaAndDataTrabalho(Long penaId, java.time.LocalDate dataTrabalho);

    @Query("SELECT COALESCE(SUM(r.minutosCumpridos), 0) FROM RegistroDeTrabalho r WHERE r.pena.idPena = :penaId")
    long somarMinutosCumpridosPorPena(@Param("penaId") Long penaId);

    void deleteByPena_IdPena(Long penaId);
}
