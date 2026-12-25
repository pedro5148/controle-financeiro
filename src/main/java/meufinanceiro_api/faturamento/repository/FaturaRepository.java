package meufinanceiro_api.faturamento.repository;

import jakarta.persistence.LockModeType;
import meufinanceiro_api.faturamento.domain.Fatura;
import meufinanceiro_api.faturamento.enums.StatusFatura;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface FaturaRepository extends JpaRepository<Fatura, Long> {

    @EntityGraph(attributePaths = {"cartao"})
    Optional<Fatura> findById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"cartao"})
    @Query("SELECT f FROM Fatura f WHERE f.id = :id")
    Optional<Fatura> findByIdForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = {"cartao"})
    List<Fatura> findAllByIdIn(Iterable<Long> ids);

    List<Fatura> findAllByCartaoIdAndStatus(Long cartaoId, StatusFatura status);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Fatura f
            SET f.status = meufinanceiro_api.faturamento.enums.StatusFatura.VENCIDA,
                f.versao = f.versao + 1
            WHERE f.status = meufinanceiro_api.faturamento.enums.StatusFatura.FECHADA
              AND f.dataVencimento < :dataReferencia
              AND (f.valorTotal - f.valorPago) > 0
            """)
    int marcarFaturasFechadasVencidas(@Param("dataReferencia") LocalDate dataReferencia);

    @EntityGraph(attributePaths = {"cartao"})
    Optional<Fatura> findByCartaoIdAndMesAno(Long cartaoId, String mesAno);

    @EntityGraph(attributePaths = {"cartao"})
    @Query("""
            SELECT f FROM Fatura f
            WHERE (:cartaoCreditoId IS NULL OR f.cartao.id = :cartaoCreditoId)
              AND (:mesAno IS NULL OR f.mesAno = :mesAno)
              AND (:status IS NULL OR f.status = :status)
            ORDER BY f.dataVencimento DESC, f.id DESC
            """)
    List<Fatura> listarComFiltros(
            @Param("cartaoCreditoId") Long cartaoCreditoId,
            @Param("mesAno") String mesAno,
            @Param("status") StatusFatura status
    );

    @Query("""
            SELECT COALESCE(SUM(f.valorTotal - f.valorPago), 0)
            FROM Fatura f
            WHERE f.cartao.id = :cartaoId
              AND f.status <> meufinanceiro_api.faturamento.enums.StatusFatura.PAGA
            """)
    BigDecimal somarLimiteUtilizadoPorCartao(@Param("cartaoId") Long cartaoId);

    interface LimiteUtilizadoCartaoProjection {
        Long getCartaoId();
        BigDecimal getLimiteUtilizado();
    }

    @Query("""
            SELECT f.cartao.id AS cartaoId,
                   COALESCE(SUM(f.valorTotal - f.valorPago), 0) AS limiteUtilizado
            FROM Fatura f
            WHERE f.cartao.id IN :cartaoIds
              AND f.status <> meufinanceiro_api.faturamento.enums.StatusFatura.PAGA
            GROUP BY f.cartao.id
            """)
    List<LimiteUtilizadoCartaoProjection> somarLimitesUtilizadosPorCartoes(@Param("cartaoIds") List<Long> cartaoIds);

    boolean existsByCartaoId(Long cartaoId);

    interface ResumoFaturaPendenteProjection {
        Long getQuantidade();
        BigDecimal getValorTotal();
    }

    @Query("""
            SELECT COUNT(f) AS quantidade,
                   COALESCE(SUM(f.valorTotal - f.valorPago), 0) AS valorTotal
            FROM Fatura f
            WHERE f.mesAno = :mesAno
              AND f.status <> meufinanceiro_api.faturamento.enums.StatusFatura.PAGA
              AND (f.valorTotal - f.valorPago) > 0
              AND (:contaId IS NULL OR f.cartao.contaPadraoId = :contaId)
            """)
    ResumoFaturaPendenteProjection resumirFaturasPendentesPorMesAno(
            @Param("mesAno") String mesAno,
            @Param("contaId") Long contaId);

    @Query("""
            SELECT COALESCE(SUM(f.valorTotal - f.valorPago), 0)
            FROM Fatura f
            WHERE f.status <> meufinanceiro_api.faturamento.enums.StatusFatura.PAGA
              AND (f.valorTotal - f.valorPago) > 0
              AND f.dataVencimento <= :dataFim
              AND f.cartao.contaPadraoId IN :contaIds
            """)
    BigDecimal somarFaturasPendentesAtePorContas(
            @Param("dataFim") LocalDate dataFim,
            @Param("contaIds") List<Long> contaIds);
}

