package meufinanceiro_api.financeiro.repository;

import meufinanceiro_api.financeiro.domain.RecebimentoReceitaAuditoria;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RecebimentoReceitaAuditoriaRepository extends JpaRepository<RecebimentoReceitaAuditoria, Long> {

    List<RecebimentoReceitaAuditoria> findAllByLancamentoIdOrderByIdAsc(Long lancamentoId);
}
