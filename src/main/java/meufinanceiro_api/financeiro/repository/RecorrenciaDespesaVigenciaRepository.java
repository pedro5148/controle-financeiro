package meufinanceiro_api.financeiro.repository;

import meufinanceiro_api.financeiro.domain.RecorrenciaDespesaVigencia;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RecorrenciaDespesaVigenciaRepository extends JpaRepository<RecorrenciaDespesaVigencia, Long> {

    @EntityGraph(attributePaths = { "conta", "categoria", "subcategoria" })
    List<RecorrenciaDespesaVigencia> findByRecorrenciaIdOrderByCompetenciaInicioAsc(Long recorrenciaId);

    Optional<RecorrenciaDespesaVigencia> findByRecorrenciaIdAndCompetenciaInicio(Long recorrenciaId, String competenciaInicio);

    void deleteByRecorrenciaIdAndCompetenciaInicioGreaterThan(Long recorrenciaId, String competenciaInicio);
}
