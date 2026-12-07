package meufinanceiro_api.financeiro.repository;

import jakarta.persistence.LockModeType;
import meufinanceiro_api.financeiro.domain.RecorrenciaDespesa;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RecorrenciaDespesaRepository extends JpaRepository<RecorrenciaDespesa, Long> {

    @EntityGraph(attributePaths = { "conta", "categoria", "subcategoria" })
    Optional<RecorrenciaDespesa> findById(Long id);

    @EntityGraph(attributePaths = { "conta", "categoria", "subcategoria" })
    List<RecorrenciaDespesa> findAllByOrderByAtivoDescDescricaoAscIdAsc();

    @EntityGraph(attributePaths = { "conta", "categoria", "subcategoria" })
    List<RecorrenciaDespesa> findByAtivoOrderByDescricaoAscIdAsc(boolean ativo);

    @Query("SELECT r.id FROM RecorrenciaDespesa r WHERE r.ativo = true ORDER BY r.id ASC")
    List<Long> findIdsAtivas();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r
            FROM RecorrenciaDespesa r
            JOIN FETCH r.conta
            JOIN FETCH r.categoria
            LEFT JOIN FETCH r.subcategoria
            WHERE r.id = :id
            """)
    Optional<RecorrenciaDespesa> findByIdForUpdate(@Param("id") Long id);
}
