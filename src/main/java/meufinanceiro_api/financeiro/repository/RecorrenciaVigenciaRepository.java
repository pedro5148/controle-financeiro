package meufinanceiro_api.financeiro.repository;

import meufinanceiro_api.financeiro.domain.RecorrenciaVigencia;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RecorrenciaVigenciaRepository extends JpaRepository<RecorrenciaVigencia, Long> {

    @EntityGraph(attributePaths = { "conta", "categoria", "subcategoria" })
    List<RecorrenciaVigencia> findByRecorrenciaIdOrderByCompetenciaInicioAsc(Long recorrenciaId);

    Optional<RecorrenciaVigencia> findByRecorrenciaIdAndCompetenciaInicio(Long recorrenciaId, String competenciaInicio);

    void deleteByRecorrenciaIdAndCompetenciaInicioGreaterThan(Long recorrenciaId, String competenciaInicio);
}
