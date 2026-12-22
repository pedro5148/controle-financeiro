package meufinanceiro_api.faturamento.service;

import lombok.RequiredArgsConstructor;
import meufinanceiro_api.faturamento.repository.CartaoCreditoRepository;
import meufinanceiro_api.faturamento.repository.FaturaRepository;
import meufinanceiro_api.faturamento.repository.PagamentoFaturaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Serviço de consultas somente leitura do bounded context Faturamento exposto para outros módulos,
 * evitando acesso direto a repositórios de faturamento e preservando o grafo acíclico entre serviços.
 */
@Service
@RequiredArgsConstructor
public class FaturamentoConsultaService {

    private final CartaoCreditoRepository cartaoCreditoRepository;
    private final FaturaRepository faturaRepository;
    private final PagamentoFaturaRepository pagamentoFaturaRepository;

    @Transactional(readOnly = true)
    public boolean existeCartaoComContaPadrao(Long contaId) {
        return cartaoCreditoRepository.existsByContaPadraoId(contaId);
    }

    @Transactional(readOnly = true)
    public boolean existePagamentoFaturaNaConta(Long contaId) {
        return pagamentoFaturaRepository.existsByContaId(contaId);
    }

    @Transactional(readOnly = true)
    public BigDecimal somarTotalPagoPorConta(Long contaId) {
        BigDecimal total = pagamentoFaturaRepository.somarTotalPagoPorConta(contaId);
        return total != null ? total : BigDecimal.ZERO;
    }

    @Transactional(readOnly = true)
    public BigDecimal somarPagamentosAPartirDePorContas(LocalDate dataCorte, List<Long> contaIds) {
        if (contaIds == null || contaIds.isEmpty()) {
            return BigDecimal.ZERO;
        }
        BigDecimal total = pagamentoFaturaRepository.somarPagamentosAPartirDePorContas(dataCorte, contaIds);
        return total != null ? total : BigDecimal.ZERO;
    }

    @Transactional(readOnly = true)
    public BigDecimal somarFaturasPendentesAtePorContas(LocalDate dataFim, List<Long> contaIds) {
        if (contaIds == null || contaIds.isEmpty()) {
            return BigDecimal.ZERO;
        }
        BigDecimal total = faturaRepository.somarFaturasPendentesAtePorContas(dataFim, contaIds);
        return total != null ? total : BigDecimal.ZERO;
    }

    @Transactional(readOnly = true)
    public FaturaRepository.ResumoFaturaPendenteProjection resumirFaturasPendentesPorMesAno(String mesAno, Long contaId) {
        return faturaRepository.resumirFaturasPendentesPorMesAno(mesAno, contaId);
    }
}
