package meufinanceiro_api.financeiro.repository;

import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.domain.RecebimentoReceita;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

public class LancamentoSpecification {
    public static Specification<Lancamento> filtroAvancado(
            String descricao,
            TipoLancamento tipo,
            StatusLancamento status,
            Long contaId,
            Long categoriaId,
            Long subcategoriaId,
            Long grupoParcelamentoId,
            Long recorrenciaId,
            Long cartaoCreditoId,
            Long faturaId,
            Integer mes,
            Integer ano) {

        if (mes != null && (mes < 1 || mes > 12)) {
            throw new RegraNegocioException("O mês informado deve estar entre 1 e 12.");
        }

        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (descricao != null && !descricao.trim().isEmpty()) {
                predicates.add(cb.like(cb.lower(root.get("descricao")), "%" + descricao.trim().toLowerCase() + "%"));
            }

            if (tipo != null) {
                predicates.add(cb.equal(root.get("tipo"), tipo));
            }

            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }

            if (contaId != null) {
                Subquery<Long> recebimentoSubquery = query.subquery(Long.class);
                Root<RecebimentoReceita> recebimentoRoot = recebimentoSubquery.from(RecebimentoReceita.class);
                recebimentoSubquery.select(cb.literal(1L))
                        .where(
                                cb.equal(recebimentoRoot.get("lancamento"), root),
                                cb.equal(recebimentoRoot.get("conta").get("id"), contaId)
                        );
                predicates.add(cb.or(
                        cb.equal(root.get("conta").get("id"), contaId),
                        cb.exists(recebimentoSubquery)
                ));
            }

            if (categoriaId != null) {
                predicates.add(cb.equal(root.get("categoria").get("id"), categoriaId));
            }

            if (subcategoriaId != null) {
                predicates.add(cb.equal(root.get("subcategoria").get("id"), subcategoriaId));
            }

            if (grupoParcelamentoId != null) {
                predicates.add(cb.equal(root.get("grupoParcelamentoId"), grupoParcelamentoId));
            }

            if (recorrenciaId != null) {
                predicates.add(cb.equal(root.get("recorrenciaId"), recorrenciaId));
            }

            if (cartaoCreditoId != null) {
                predicates.add(cb.equal(root.get("cartaoCreditoId"), cartaoCreditoId));
            }

            if (faturaId != null) {
                predicates.add(cb.equal(root.get("faturaId"), faturaId));
            }

            if (mes != null || ano != null) {
                LocalDate start;
                LocalDate end;
                if (mes != null) {
                    int anoFiltro = (ano != null) ? ano : LocalDate.now().getYear();
                    YearMonth ym = YearMonth.of(anoFiltro, mes);
                    start = ym.atDay(1);
                    end = ym.atEndOfMonth();
                } else {
                    start = LocalDate.of(ano, 1, 1);
                    end = LocalDate.of(ano, 12, 31);
                }

                predicates.add(cb.between(root.get("dataVencimento"), start, end));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}