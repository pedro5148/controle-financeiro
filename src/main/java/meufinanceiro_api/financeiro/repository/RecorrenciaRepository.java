package meufinanceiro_api.financeiro.repository;

import jakarta.persistence.LockModeType;
import meufinanceiro_api.financeiro.domain.Recorrencia;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RecorrenciaRepository extends JpaRepository<Recorrencia, Long> {

    @EntityGraph(attributePaths = { "conta", "categoria", "subcategoria" })
    Optional<Recorrencia> findById(Long id);

    @EntityGraph(attributePaths = { "conta", "categoria", "subcategoria" })
    @Query("""
            SELECT r
            FROM Recorrencia r
            WHERE (:ativo IS NULL OR r.ativo = :ativo)
              AND (:tipo IS NULL OR r.tipo = :tipo)
            ORDER BY r.ativo DESC, r.descricao ASC, r.id ASC
            """)
    List<Recorrencia> findByFiltros(
            @Param("ativo") Boolean ativo,
            @Param("tipo") TipoLancamento tipo);

    @Query("SELECT r.id FROM Recorrencia r WHERE r.ativo = true ORDER BY r.id ASC")
    List<Long> findIdsAtivas();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r
            FROM Recorrencia r
            JOIN FETCH r.conta
            JOIN FETCH r.categoria
            LEFT JOIN FETCH r.subcategoria
            WHERE r.id = :id
            """)
    Optional<Recorrencia> findByIdForUpdate(@Param("id") Long id);
}
