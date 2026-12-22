package meufinanceiro_api.faturamento.repository;

import jakarta.persistence.LockModeType;
import meufinanceiro_api.faturamento.domain.PagamentoFatura;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface PagamentoFaturaRepository extends JpaRepository<PagamentoFatura, Long> {

    @EntityGraph(attributePaths = {"fatura"})
    List<PagamentoFatura> findAllByFaturaIdOrderByDataPagamentoDescIdDesc(Long faturaId);

    @EntityGraph(attributePaths = {"fatura"})
    Optional<PagamentoFatura> findByIdAndFaturaId(Long id, Long faturaId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"fatura"})
    @Query("SELECT p FROM PagamentoFatura p WHERE p.id = :id AND p.fatura.id = :faturaId")
    Optional<PagamentoFatura> findByIdAndFaturaIdForUpdate(@Param("id") Long id, @Param("faturaId") Long faturaId);

    @Query("SELECT COALESCE(SUM(p.valor), 0) FROM PagamentoFatura p WHERE p.fatura.id = :faturaId")
    BigDecimal somarValorPorFaturaId(@Param("faturaId") Long faturaId);

    Optional<PagamentoFatura> findFirstByFaturaIdOrderByDataPagamentoDescIdDesc(Long faturaId);

    boolean existsByContaId(Long contaId);

    @Query("SELECT COALESCE(SUM(p.valor), 0) FROM PagamentoFatura p WHERE p.contaId = :contaId")
    BigDecimal somarTotalPagoPorConta(@Param("contaId") Long contaId);

    @Query("""
            SELECT COALESCE(SUM(p.valor), 0)
            FROM PagamentoFatura p
            WHERE p.dataPagamento >= :dataCorte
              AND p.contaId IN :contaIds
            """)
    BigDecimal somarPagamentosAPartirDePorContas(
            @Param("dataCorte") LocalDate dataCorte,
            @Param("contaIds") List<Long> contaIds);
}
