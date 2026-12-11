package meufinanceiro_api.financeiro.repository;

import meufinanceiro_api.financeiro.domain.RecebimentoReceita;
import meufinanceiro_api.financeiro.dto.CategoriaSubcategoriaResumoProjection;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface RecebimentoReceitaRepository extends JpaRepository<RecebimentoReceita, Long> {

    @EntityGraph(attributePaths = {"lancamento", "conta"})
    List<RecebimentoReceita> findAllByLancamentoIdOrderByDataRecebimentoDescIdDesc(Long lancamentoId);

    @EntityGraph(attributePaths = {"lancamento", "conta"})
    Optional<RecebimentoReceita> findByIdAndLancamentoId(Long id, Long lancamentoId);

    Optional<RecebimentoReceita> findFirstByLancamentoIdOrderByDataRecebimentoDescIdDesc(Long lancamentoId);

    boolean existsByLancamentoId(Long lancamentoId);

    boolean existsByContaId(Long contaId);

    @Query("SELECT COALESCE(SUM(r.valor), 0) FROM RecebimentoReceita r WHERE r.lancamento.id = :lancamentoId")
    BigDecimal somarValorPorLancamentoId(@Param("lancamentoId") Long lancamentoId);

    @Query("SELECT COALESCE(SUM(r.valor), 0) FROM RecebimentoReceita r WHERE r.conta.id = :contaId")
    BigDecimal somarTotalRecebidoPorConta(@Param("contaId") Long contaId);

    @Query("""
            SELECT COALESCE(SUM(r.valor), 0)
            FROM RecebimentoReceita r
            JOIN r.conta co
            WHERE r.dataRecebimento >= :dataCorte
              AND ((:contaId IS NULL AND co.ativo = true) OR (co.id = :contaId))
            """)
    BigDecimal somarRecebimentosAPartirDe(
            @Param("dataCorte") LocalDate dataCorte,
            @Param("contaId") Long contaId);

    @Query("""
            SELECT new meufinanceiro_api.financeiro.dto.CategoriaSubcategoriaResumoProjection(
                c.id,
                c.nome,
                s.id,
                s.nome,
                COALESCE(SUM(r.valor), 0),
                COUNT(DISTINCT l.id)
            )
            FROM RecebimentoReceita r
            JOIN r.lancamento l
            JOIN l.categoria c
            LEFT JOIN l.subcategoria s
            WHERE l.tipo = meufinanceiro_api.financeiro.enums.TipoLancamento.RECEITA
              AND l.pagamentoFaturaId IS NULL
              AND (:contaId IS NULL OR r.conta.id = :contaId)
              AND (:cartaoCreditoId IS NULL OR l.cartaoCreditoId = :cartaoCreditoId)
              AND l.dataVencimento BETWEEN :dataInicio AND :dataFim
            GROUP BY c.id, c.nome, s.id, s.nome
            """)
    List<CategoriaSubcategoriaResumoProjection> agruparRecebimentosPorCategoriaESubcategoria(
            @Param("contaId") Long contaId,
            @Param("cartaoCreditoId") Long cartaoCreditoId,
            @Param("dataInicio") LocalDate dataInicio,
            @Param("dataFim") LocalDate dataFim);
}
