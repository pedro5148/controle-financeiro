package meufinanceiro_api.financeiro.service;

import meufinanceiro_api.faturamento.repository.CartaoCreditoRepository;
import meufinanceiro_api.faturamento.repository.FaturaRepository;
import meufinanceiro_api.faturamento.repository.PagamentoFaturaRepository;
import meufinanceiro_api.faturamento.service.FaturamentoConsultaService;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ContaSaldosMensaisTest {
    private final ContaRepository contas = mock(ContaRepository.class);
    private final LancamentoRepository lancamentos = mock(LancamentoRepository.class);
    private final CartaoCreditoRepository cartoes = mock(CartaoCreditoRepository.class);
    private final FaturaRepository faturas = mock(FaturaRepository.class);
    private final PagamentoFaturaRepository pagamentos = mock(PagamentoFaturaRepository.class);
    private final FaturamentoConsultaService faturamentoConsulta = new FaturamentoConsultaService(cartoes, faturas, pagamentos);
    private final ContaService service = new ContaService(contas, null, lancamentos, faturamentoConsulta, null, null);
    private final YearMonth mes = YearMonth.now().minusMonths(1);
    private final LocalDate corte = mes.plusMonths(1).atDay(1);

    @Test
    void receitaEfetivadaNoMesSeguinteNaoEntraNoRealizadoDoMesFiltrado() {
        when(contas.somarSaldoTotalContasAtivas()).thenReturn(new BigDecimal("292.91"));
        when(lancamentos.somarEntradasEfetivadasAPartirDe(corte, null)).thenReturn(new BigDecimal("200.00"));
        var saldo = service.obterSaldosMensais(mes.getMonthValue(), mes.getYear(), null);
        assertEquals(new BigDecimal("292.91"), saldo.saldoAtual());
        assertEquals(new BigDecimal("92.91"), saldo.saldoRealizadoPeriodo());
        assertEquals(saldo.saldoRealizadoPeriodo(), saldo.saldoPrevistoFimMes());
    }

    @Test
    void despesaEPagamentoDeFaturaPosterioresSaoDevolvidosAoSaldoHistoricoDaConta() {
        Conta conta = new Conta(); conta.setSaldoAtual(new BigDecimal("292.91"));
        when(contas.findById(7L)).thenReturn(Optional.of(conta));
        when(lancamentos.somarSaidasEfetivadasAPartirDe(corte, 7L)).thenReturn(new BigDecimal("100.00"));
        when(pagamentos.somarPagamentosAPartirDePorContas(corte, java.util.List.of(7L))).thenReturn(new BigDecimal("50.00"));
        var saldo = service.obterSaldosMensais(mes.getMonthValue(), mes.getYear(), 7L);
        assertEquals(new BigDecimal("442.91"), saldo.saldoRealizadoPeriodo());
        assertEquals(new BigDecimal("292.91"), saldo.saldoAtual());
    }

    @Test
    void pendenciasAfetamPrevisaoMasNaoSaldoRealizado() {
        when(contas.somarSaldoTotalContasAtivas()).thenReturn(new BigDecimal("300.00"));
        when(lancamentos.somarEntradasPendentesAte(mes.atEndOfMonth(), null)).thenReturn(new BigDecimal("200.00"));
        when(lancamentos.somarSaidasPendentesAte(mes.atEndOfMonth(), null)).thenReturn(new BigDecimal("50.00"));
        var saldo = service.obterSaldosMensais(mes.getMonthValue(), mes.getYear(), null);
        assertEquals(new BigDecimal("300.00"), saldo.saldoRealizadoPeriodo());
        assertEquals(new BigDecimal("450.00"), saldo.saldoPrevistoFimMes());
    }

    @Test
    void mesAtualEFuturoLimitamRealizadoAHoje() {
        when(contas.somarSaldoTotalContasAtivas()).thenReturn(new BigDecimal("300.00"));
        LocalDate amanha = LocalDate.now().plusDays(1);
        when(lancamentos.somarEntradasEfetivadasAPartirDe(amanha, null)).thenReturn(new BigDecimal("100.00"));
        for (YearMonth periodo : new YearMonth[]{YearMonth.now(), YearMonth.now().plusMonths(2)}) {
            var saldo = service.obterSaldosMensais(periodo.getMonthValue(), periodo.getYear(), null);
            assertEquals(new BigDecimal("200.00"), saldo.saldoRealizadoPeriodo());
            assertEquals(new BigDecimal("300.00"), saldo.saldoAtual());
        }
    }
}
