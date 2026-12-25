package meufinanceiro_api.financeiro.repository;

import jakarta.annotation.Nullable;
import jakarta.persistence.LockModeType;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.dto.CategoriaSubcategoriaResumoProjection;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
public interface LancamentoRepository extends JpaRepository<Lancamento, Long>, JpaSpecificationExecutor<Lancamento> {

    @EntityGraph(attributePaths = { "conta", "contaDestino", "categoria", "subcategoria" })
    Optional<Lancamento> findById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM Lancamento l WHERE l.id = :id")
    Optional<Lancamento> findByIdForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = { "conta", "contaDestino", "categoria", "subcategoria" })
    Page<Lancamento> findAll(@Nullable Specification<Lancamento> spec, Pageable pageable);

    @EntityGraph(attributePaths = { "conta", "contaDestino", "categoria", "subcategoria" })
    Page<Lancamento> findAll(Pageable pageable);

    List<Lancamento> findByDataLancamentoBetween(LocalDate startDate, LocalDate endDate);

    List<Lancamento> findByGrupoParcelamentoIdAndStatusAndIdNot(
            Long grupoParcelamentoId,
            StatusLancamento status,
            Long id);

    Optional<Lancamento> findFirstByGrupoParcelamentoIdAndStatus(
            Long grupoParcelamentoId,
            StatusLancamento status);

    @EntityGraph(attributePaths = { "conta", "contaDestino" })
    List<Lancamento> findByGrupoParcelamentoIdAndParcelaAtualGreaterThanEqualOrderByParcelaAtualAsc(
            Long grupoParcelamentoId, Integer parcelaAtual);

    @Query("SELECT l.competenciaMensal FROM Lancamento l WHERE l.recorrenciaId = :recorrenciaId AND l.competenciaMensal IS NOT NULL")
    Set<String> findCompetenciasByRecorrenciaId(@Param("recorrenciaId") Long recorrenciaId);

    @EntityGraph(attributePaths = { "conta", "categoria", "subcategoria" })
    @Query("""
            SELECT l
            FROM Lancamento l
            WHERE l.recorrenciaId = :recorrenciaId
              AND l.status = :status
              AND l.competenciaMensal >= :competenciaMensal
              AND COALESCE(l.valorRecebido, 0) = 0
            ORDER BY l.competenciaMensal ASC
            """)
    List<Lancamento> findPendentesSemRecebimentosParaRecorrenciaAPartirDe(
            @Param("recorrenciaId") Long recorrenciaId,
            @Param("status") StatusLancamento status,
            @Param("competenciaMensal") String competenciaMensal);

    @Modifying
    @Query(value = """
            INSERT INTO lancamentos (
                tipo,
                descricao,
                valor,
                valor_original,
                tipo_ajuste,
                valor_ajuste,
                conta_id,
                categoria_id,
                subcategoria_id,
                data_lancamento,
                data_vencimento,
                data_efetivacao,
                status,
                observacoes,
                tipo_recorrencia,
                recorrencia_id,
                competencia_mensal,
                valor_recebido
            ) VALUES (
                :tipo,
                :descricao,
                :valor,
                :valor,
                'NENHUM',
                0.00,
                :contaId,
                :categoriaId,
                CAST(:subcategoriaId AS BIGINT),
                :dataLancamento,
                :dataVencimento,
                NULL,
                'PENDENTE',
                CAST(:observacoes AS TEXT),
                'FIXO_MENSAL',
                :recorrenciaId,
                :competenciaMensal,
                0.00
            )
            ON CONFLICT (recorrencia_id, competencia_mensal) DO NOTHING
            """, nativeQuery = true)
    int inserirOcorrenciaFixaSeNaoExistir(
            @Param("tipo") String tipo,
            @Param("descricao") String descricao,
            @Param("valor") BigDecimal valor,
            @Param("contaId") Long contaId,
            @Param("categoriaId") Long categoriaId,
            @Param("subcategoriaId") Long subcategoriaId,
            @Param("dataLancamento") LocalDate dataLancamento,
            @Param("dataVencimento") LocalDate dataVencimento,
            @Param("observacoes") String observacoes,
            @Param("recorrenciaId") Long recorrenciaId,
            @Param("competenciaMensal") String competenciaMensal);

    boolean existsByCategoriaId(Long categoriaId);

    boolean existsBySubcategoriaId(Long subcategoriaId);

    boolean existsByContaId(Long contaId);

    boolean existsByContaDestinoId(Long contaDestinoId);

    boolean existsByCartaoCreditoId(Long cartaoCreditoId);

    List<Lancamento> findAllByFaturaId(Long faturaId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Lancamento l SET l.dataVencimento = :novaDataVencimento WHERE l.faturaId = :faturaId")
    int atualizarDataVencimentoPorFaturaId(
            @Param("faturaId") Long faturaId,
            @Param("novaDataVencimento") LocalDate novaDataVencimento);

    @Query("SELECT COALESCE(SUM(l.valor), 0) FROM Lancamento l WHERE l.faturaId = :faturaId")
    BigDecimal somarValorPorFaturaId(@Param("faturaId") Long faturaId);

    Optional<Lancamento> findByPagamentoFaturaId(Long pagamentoFaturaId);

    void deleteByPagamentoFaturaId(Long pagamentoFaturaId);

    @Query("""
            SELECT COALESCE(SUM(l.valor), 0)
            FROM Lancamento l
            WHERE l.status = meufinanceiro_api.financeiro.enums.StatusLancamento.EFETIVADO
              AND l.pagamentoFaturaId IS NULL
              AND (
                  (l.tipo = meufinanceiro_api.financeiro.enums.TipoLancamento.RECEITA
                   AND l.valorRecebido = 0
                   AND l.conta.id = :contaId)
                  OR (l.tipo = meufinanceiro_api.financeiro.enums.TipoLancamento.TRANSFERENCIA
                      AND l.contaDestino.id = :contaId)
              )
            """)
    BigDecimal somarEntradasEfetivadasPorConta(@Param("contaId") Long contaId);

    @Query("""
            SELECT COALESCE(SUM(l.valor), 0)
            FROM Lancamento l
            WHERE l.status = meufinanceiro_api.financeiro.enums.StatusLancamento.EFETIVADO
              AND l.conta.id = :contaId
              AND l.pagamentoFaturaId IS NULL
              AND l.tipo IN (
                  meufinanceiro_api.financeiro.enums.TipoLancamento.DESPESA,
                  meufinanceiro_api.financeiro.enums.TipoLancamento.TRANSFERENCIA
              )
            """)
    BigDecimal somarSaidasEfetivadasPorConta(@Param("contaId") Long contaId);

    @Query("""
            SELECT COALESCE(SUM(l.valor), 0)
            FROM Lancamento l
            LEFT JOIN l.conta co
            LEFT JOIN l.contaDestino cd
            WHERE l.status = meufinanceiro_api.financeiro.enums.StatusLancamento.EFETIVADO
              AND l.cartaoCreditoId IS NULL
              AND l.pagamentoFaturaId IS NULL
              AND COALESCE(l.dataEfetivacao, l.dataLancamento) >= :dataCorte
              AND (
                  (l.tipo = meufinanceiro_api.financeiro.enums.TipoLancamento.RECEITA
                   AND l.valorRecebido = 0
                   AND ((:contaId IS NULL AND co.ativo = true) OR (co.id = :contaId)))
                  OR
                  (l.tipo = meufinanceiro_api.financeiro.enums.TipoLancamento.TRANSFERENCIA
                   AND ((:contaId IS NULL AND cd.ativo = true) OR (cd.id = :contaId)))
              )
            """)
    BigDecimal somarEntradasEfetivadasAPartirDe(
            @Param("dataCorte") LocalDate dataCorte,
            @Param("contaId") Long contaId);

    @Query("""
            SELECT COALESCE(SUM(l.valor), 0)
            FROM Lancamento l
            JOIN l.conta co
            WHERE l.status = meufinanceiro_api.financeiro.enums.StatusLancamento.EFETIVADO
              AND l.cartaoCreditoId IS NULL
              AND l.pagamentoFaturaId IS NULL
              AND COALESCE(l.dataEfetivacao, l.dataLancamento) >= :dataCorte
              AND ((:contaId IS NULL AND co.ativo = true) OR (co.id = :contaId))
              AND l.tipo IN (
                  meufinanceiro_api.financeiro.enums.TipoLancamento.DESPESA,
                  meufinanceiro_api.financeiro.enums.TipoLancamento.TRANSFERENCIA
              )
            """)
    BigDecimal somarSaidasEfetivadasAPartirDe(
            @Param("dataCorte") LocalDate dataCorte,
            @Param("contaId") Long contaId);

    @Query("""
            SELECT COALESCE(SUM(l.valor - l.valorRecebido), 0)
            FROM Lancamento l
            LEFT JOIN l.conta co
            LEFT JOIN l.contaDestino cd
            WHERE l.status = meufinanceiro_api.financeiro.enums.StatusLancamento.PENDENTE
              AND l.cartaoCreditoId IS NULL
              AND l.pagamentoFaturaId IS NULL
              AND l.dataVencimento <= :dataFim
              AND (
                  (l.tipo = meufinanceiro_api.financeiro.enums.TipoLancamento.RECEITA
                   AND ((:contaId IS NULL AND co.ativo = true) OR (co.id = :contaId)))
                  OR
                  (l.tipo = meufinanceiro_api.financeiro.enums.TipoLancamento.TRANSFERENCIA
                   AND ((:contaId IS NULL AND cd.ativo = true) OR (cd.id = :contaId)))
              )
            """)
    BigDecimal somarEntradasPendentesAte(
            @Param("dataFim") LocalDate dataFim,
            @Param("contaId") Long contaId);

    @Query("""
            SELECT COALESCE(SUM(l.valor), 0)
            FROM Lancamento l
            JOIN l.conta co
            WHERE l.status = meufinanceiro_api.financeiro.enums.StatusLancamento.PENDENTE
              AND l.cartaoCreditoId IS NULL
              AND l.pagamentoFaturaId IS NULL
              AND l.dataVencimento <= :dataFim
              AND ((:contaId IS NULL AND co.ativo = true) OR (co.id = :contaId))
              AND l.tipo IN (
                  meufinanceiro_api.financeiro.enums.TipoLancamento.DESPESA,
                  meufinanceiro_api.financeiro.enums.TipoLancamento.TRANSFERENCIA
              )
            """)
    BigDecimal somarSaidasPendentesAte(
            @Param("dataFim") LocalDate dataFim,
            @Param("contaId") Long contaId);

    public interface ResumoPendenteTipoProjection {
        TipoLancamento getTipo();
        Long getQuantidade();
        BigDecimal getValorTotal();
    }

    @Query("""
            SELECT l.tipo AS tipo,
                   COUNT(l) AS quantidade,
                   COALESCE(SUM(l.valor - l.valorRecebido), 0) AS valorTotal
            FROM Lancamento l
            WHERE l.status = meufinanceiro_api.financeiro.enums.StatusLancamento.PENDENTE
              AND l.cartaoCreditoId IS NULL
              AND l.pagamentoFaturaId IS NULL
              AND l.dataVencimento BETWEEN :dataInicio AND :dataFim
              AND (:contaId IS NULL OR l.conta.id = :contaId)
            GROUP BY l.tipo
            """)
    List<ResumoPendenteTipoProjection> resumirPendentesNormaisPorPeriodo(
            @Param("dataInicio") LocalDate dataInicio,
            @Param("dataFim") LocalDate dataFim,
            @Param("contaId") Long contaId);

    public interface LancamentoSugestaoProjection {
        String getDescricao();
        Long getCategoriaId();
        String getCategoriaNome();
        Boolean getCategoriaAtivo();
        Boolean getCategoriaIncluirNaProjecaoRenda();
        Long getSubcategoriaId();
        String getSubcategoriaNome();
        Boolean getSubcategoriaAtivo();
    }

    @Query(value = """
            WITH lancamentos_filtrados AS (
                SELECT
                    TRIM(l.descricao) AS descricao,
                    LOWER(TRIM(l.descricao)) AS descricao_key,
                    l.id,
                    l.data_lancamento,
                    c.id AS categoria_id,
                    c.nome AS categoria_nome,
                    c.ativo AS categoria_ativo,
                    c.incluir_na_projecao_renda AS categoria_incluir_na_projecao_renda,
                    s.id AS subcategoria_id,
                    s.nome AS subcategoria_nome,
                    s.ativo AS subcategoria_ativo,
                    word_similarity(:termo, l.descricao) AS sim_score
                FROM lancamentos l
                JOIN categorias c ON c.id = l.categoria_id
                LEFT JOIN subcategorias s ON s.id = l.subcategoria_id
                WHERE (:tipo IS NULL OR l.tipo = :tipo)
                  AND l.pagamento_fatura_id IS NULL
                  AND (
                      l.descricao ILIKE CONCAT('%', :termo, '%')
                      OR (
                          CHAR_LENGTH(:termo) >= 6
                          AND word_similarity(:termo, l.descricao) >= 0.6
                      )
                  )
            ),
            agrupado AS (
                SELECT DISTINCT ON (descricao_key)
                    descricao,
                    categoria_id AS categoriaId,
                    categoria_nome AS categoriaNome,
                    categoria_ativo AS categoriaAtivo,
                    categoria_incluir_na_projecao_renda AS categoriaIncluirNaProjecaoRenda,
                    subcategoria_id AS subcategoriaId,
                    subcategoria_nome AS subcategoriaNome,
                    subcategoria_ativo AS subcategoriaAtivo,
                    sim_score,
                    COUNT(*) OVER (PARTITION BY descricao_key) AS frequencia,
                    id AS ultimo_id
                FROM lancamentos_filtrados
                ORDER BY
                    descricao_key,
                    categoria_ativo DESC,
                    (subcategoria_id IS NULL OR subcategoria_ativo = true) DESC,
                    data_lancamento DESC,
                    id DESC
            )
            SELECT
                descricao,
                categoriaId,
                categoriaNome,
                categoriaAtivo,
                categoriaIncluirNaProjecaoRenda,
                subcategoriaId,
                subcategoriaNome,
                subcategoriaAtivo
            FROM agrupado
            ORDER BY
                CASE WHEN LOWER(descricao) LIKE LOWER(CONCAT(:termo, '%')) THEN 0 ELSE 1 END,
                sim_score DESC,
                frequencia DESC,
                ultimo_id DESC
            LIMIT :limite
            """, nativeQuery = true)
    List<LancamentoSugestaoProjection> buscarSugestoesPorDescricao(
            @Param("termo") String termo,
            @Param("tipo") String tipo,
            @Param("limite") int limite);

    @Query("""
            SELECT new meufinanceiro_api.financeiro.dto.CategoriaSubcategoriaResumoProjection(
                c.id,
                c.nome,
                s.id,
                s.nome,
                COALESCE(SUM(l.valor), 0),
                COUNT(l.id)
            )
            FROM Lancamento l
            JOIN l.categoria c
            LEFT JOIN l.subcategoria s
            LEFT JOIN l.conta co
            WHERE l.tipo = :tipo
              AND l.pagamentoFaturaId IS NULL
              AND (:status IS NULL OR l.status = :status)
              AND (:contaId IS NULL OR co.id = :contaId)
              AND (:cartaoCreditoId IS NULL OR l.cartaoCreditoId = :cartaoCreditoId)
              AND l.dataVencimento BETWEEN :dataInicio AND :dataFim
            GROUP BY c.id, c.nome, s.id, s.nome
            """)
    List<CategoriaSubcategoriaResumoProjection> agruparPorCategoriaESubcategoria(
            @Param("tipo") TipoLancamento tipo,
            @Param("status") StatusLancamento status,
            @Param("contaId") Long contaId,
            @Param("cartaoCreditoId") Long cartaoCreditoId,
            @Param("dataInicio") LocalDate dataInicio,
            @Param("dataFim") LocalDate dataFim);

    @Query("""
            SELECT new meufinanceiro_api.financeiro.dto.CategoriaSubcategoriaResumoProjection(
                c.id,
                c.nome,
                s.id,
                s.nome,
                COALESCE(SUM(l.valor - l.valorRecebido), 0),
                COUNT(l.id)
            )
            FROM Lancamento l
            JOIN l.categoria c
            LEFT JOIN l.subcategoria s
            LEFT JOIN l.conta co
            WHERE l.tipo = meufinanceiro_api.financeiro.enums.TipoLancamento.RECEITA
              AND l.status = meufinanceiro_api.financeiro.enums.StatusLancamento.PENDENTE
              AND l.pagamentoFaturaId IS NULL
              AND (:contaId IS NULL OR co.id = :contaId)
              AND (:cartaoCreditoId IS NULL OR l.cartaoCreditoId = :cartaoCreditoId)
              AND l.dataVencimento BETWEEN :dataInicio AND :dataFim
            GROUP BY c.id, c.nome, s.id, s.nome
            """)
    List<CategoriaSubcategoriaResumoProjection> agruparReceitasPendentesPorCategoriaESubcategoria(
            @Param("contaId") Long contaId,
            @Param("cartaoCreditoId") Long cartaoCreditoId,
            @Param("dataInicio") LocalDate dataInicio,
            @Param("dataFim") LocalDate dataFim);

    @Query("""
            SELECT new meufinanceiro_api.financeiro.dto.CategoriaSubcategoriaResumoProjection(
                c.id,
                c.nome,
                s.id,
                s.nome,
                COALESCE(SUM(l.valor), 0),
                COUNT(l.id)
            )
            FROM Lancamento l
            JOIN l.categoria c
            LEFT JOIN l.subcategoria s
            LEFT JOIN l.conta co
            WHERE l.tipo = meufinanceiro_api.financeiro.enums.TipoLancamento.RECEITA
              AND l.valorRecebido = 0
              AND l.pagamentoFaturaId IS NULL
              AND (:status IS NULL OR l.status = :status)
              AND (:contaId IS NULL OR co.id = :contaId)
              AND (:cartaoCreditoId IS NULL OR l.cartaoCreditoId = :cartaoCreditoId)
              AND l.dataVencimento BETWEEN :dataInicio AND :dataFim
            GROUP BY c.id, c.nome, s.id, s.nome
            """)
    List<CategoriaSubcategoriaResumoProjection> agruparReceitasSemRecebimentosParciaisPorCategoriaESubcategoria(
            @Param("status") StatusLancamento status,
            @Param("contaId") Long contaId,
            @Param("cartaoCreditoId") Long cartaoCreditoId,
            @Param("dataInicio") LocalDate dataInicio,
            @Param("dataFim") LocalDate dataFim);

    @Query("""
            SELECT new meufinanceiro_api.financeiro.dto.CategoriaSubcategoriaResumoProjection(
                c.id,
                c.nome,
                s.id,
                s.nome,
                COALESCE(SUM(l.valor), 0),
                COUNT(l.id)
            )
            FROM Lancamento l
            JOIN l.categoria c
            LEFT JOIN l.subcategoria s
            WHERE l.tipo = meufinanceiro_api.financeiro.enums.TipoLancamento.RECEITA
              AND l.pagamentoFaturaId IS NULL
              AND (:cartaoCreditoId IS NULL OR l.cartaoCreditoId = :cartaoCreditoId)
              AND l.dataVencimento BETWEEN :dataInicio AND :dataFim
            GROUP BY c.id, c.nome, s.id, s.nome
            """)
    List<CategoriaSubcategoriaResumoProjection> agruparTodasReceitasSemFiltroContaPorCategoriaESubcategoria(
            @Param("cartaoCreditoId") Long cartaoCreditoId,
            @Param("dataInicio") LocalDate dataInicio,
            @Param("dataFim") LocalDate dataFim);

    @Query("""
            SELECT new meufinanceiro_api.financeiro.dto.CategoriaSubcategoriaResumoProjection(
                c.id,
                c.nome,
                s.id,
                s.nome,
                COALESCE(SUM(l.valor - l.valorRecebido), 0),
                0L
            )
            FROM Lancamento l
            JOIN l.categoria c
            LEFT JOIN l.subcategoria s
            JOIN l.conta co
            WHERE l.tipo = meufinanceiro_api.financeiro.enums.TipoLancamento.RECEITA
              AND l.status = meufinanceiro_api.financeiro.enums.StatusLancamento.PENDENTE
              AND l.valorRecebido > 0
              AND l.pagamentoFaturaId IS NULL
              AND co.id = :contaId
              AND (:cartaoCreditoId IS NULL OR l.cartaoCreditoId = :cartaoCreditoId)
              AND l.dataVencimento BETWEEN :dataInicio AND :dataFim
              AND EXISTS (
                  SELECT 1 FROM RecebimentoReceita r
                  WHERE r.lancamento.id = l.id AND r.conta.id = :contaId
              )
            GROUP BY c.id, c.nome, s.id, s.nome
            """)
    List<CategoriaSubcategoriaResumoProjection> agruparSaldoRestanteReceitasParciaisComRecebimentoNaConta(
            @Param("contaId") Long contaId,
            @Param("cartaoCreditoId") Long cartaoCreditoId,
            @Param("dataInicio") LocalDate dataInicio,
            @Param("dataFim") LocalDate dataFim);

    @Query("""
            SELECT new meufinanceiro_api.financeiro.dto.CategoriaSubcategoriaResumoProjection(
                c.id,
                c.nome,
                s.id,
                s.nome,
                COALESCE(SUM(l.valor - l.valorRecebido), 0),
                COUNT(l.id)
            )
            FROM Lancamento l
            JOIN l.categoria c
            LEFT JOIN l.subcategoria s
            JOIN l.conta co
            WHERE l.tipo = meufinanceiro_api.financeiro.enums.TipoLancamento.RECEITA
              AND l.status = meufinanceiro_api.financeiro.enums.StatusLancamento.PENDENTE
              AND l.valorRecebido > 0
              AND l.pagamentoFaturaId IS NULL
              AND co.id = :contaId
              AND (:cartaoCreditoId IS NULL OR l.cartaoCreditoId = :cartaoCreditoId)
              AND l.dataVencimento BETWEEN :dataInicio AND :dataFim
              AND NOT EXISTS (
                  SELECT 1 FROM RecebimentoReceita r
                  WHERE r.lancamento.id = l.id AND r.conta.id = :contaId
              )
            GROUP BY c.id, c.nome, s.id, s.nome
            """)
    List<CategoriaSubcategoriaResumoProjection> agruparSaldoRestanteReceitasParciaisSemRecebimentoNaConta(
            @Param("contaId") Long contaId,
            @Param("cartaoCreditoId") Long cartaoCreditoId,
            @Param("dataInicio") LocalDate dataInicio,
            @Param("dataFim") LocalDate dataFim);
}
