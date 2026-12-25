package meufinanceiro_api.faturamento.service;

import meufinanceiro_api.faturamento.domain.CartaoCredito;
import meufinanceiro_api.faturamento.domain.Fatura;
import meufinanceiro_api.faturamento.domain.PagamentoFatura;
import meufinanceiro_api.faturamento.dto.PagamentoFaturaRequestDTO;
import meufinanceiro_api.faturamento.enums.StatusFatura;
import meufinanceiro_api.faturamento.mapper.FaturaMapper;
import meufinanceiro_api.faturamento.mapper.PagamentoFaturaMapper;
import meufinanceiro_api.faturamento.repository.FaturaRepository;
import meufinanceiro_api.faturamento.repository.PagamentoFaturaRepository;
import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.enums.CategoriaSistema;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.mapper.LancamentoMapper;
import meufinanceiro_api.financeiro.repository.CategoriaRepository;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.SubcategoriaRepository;
import meufinanceiro_api.financeiro.service.CategoriaService;
import meufinanceiro_api.financeiro.service.FinanceiroFaturamentoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class FaturaServicePagamentoTest {

    private final FaturaRepository faturaRepository = mock(FaturaRepository.class);
    private final PagamentoFaturaRepository pagamentoFaturaRepository = mock(PagamentoFaturaRepository.class);
    private final ContaRepository contaRepository = mock(ContaRepository.class);
    private final CategoriaRepository categoriaRepository = mock(CategoriaRepository.class);
    private final SubcategoriaRepository subcategoriaRepository = mock(SubcategoriaRepository.class);
    private final CategoriaService categoriaService = mock(CategoriaService.class);
    private final LancamentoRepository lancamentoRepository = mock(LancamentoRepository.class);
    private final LancamentoMapper lancamentoMapper = mock(LancamentoMapper.class);
    private final FaturaMapper faturaMapper = mock(FaturaMapper.class);
    private final PagamentoFaturaMapper pagamentoFaturaMapper = mock(PagamentoFaturaMapper.class);

    private final FinanceiroFaturamentoService financeiroFaturamentoService = new FinanceiroFaturamentoService(
            contaRepository,
            categoriaRepository,
            subcategoriaRepository,
            lancamentoRepository,
            categoriaService,
            lancamentoMapper
    );

    private final FaturaService faturaService = new FaturaService(
            faturaRepository,
            pagamentoFaturaRepository,
            financeiroFaturamentoService,
            faturaMapper,
            pagamentoFaturaMapper
    );

    private CartaoCredito cartao;
    private Conta conta;
    private Fatura fatura;
    private Lancamento compra1;
    private Lancamento compra2;

    @BeforeEach
    void setUp() {
        conta = new Conta();
        conta.setId(1L);
        conta.setNome("Mercado Pago");
        conta.setAtivo(true);
        conta.setSaldoAtual(new BigDecimal("1000.00"));

        cartao = new CartaoCredito();
        cartao.setId(10L);
        cartao.setNome("Mercado Pago");
        cartao.setDiaFechamento(5);
        cartao.setDiaVencimento(12);
        cartao.setContaPadraoId(1L);

        fatura = new Fatura();
        fatura.setId(100L);
        fatura.setCartao(cartao);
        fatura.setMesAno("11/2026");
        fatura.setValorTotal(new BigDecimal("500.00"));
        fatura.setValorPago(BigDecimal.ZERO);
        fatura.setStatus(StatusFatura.ABERTA);

        compra1 = new Lancamento();
        compra1.setId(201L);
        compra1.setTipo(TipoLancamento.DESPESA);
        compra1.setValor(new BigDecimal("300.00"));
        compra1.setStatus(StatusLancamento.PENDENTE);
        compra1.setFaturaId(100L);

        compra2 = new Lancamento();
        compra2.setId(202L);
        compra2.setTipo(TipoLancamento.DESPESA);
        compra2.setValor(new BigDecimal("200.00"));
        compra2.setStatus(StatusLancamento.PENDENTE);
        compra2.setFaturaId(100L);

        when(faturaRepository.findById(100L)).thenReturn(Optional.of(fatura));
        when(faturaRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(fatura));
        when(faturaRepository.saveAndFlush(any(Fatura.class))).thenAnswer(inv -> inv.getArgument(0));
        when(faturaRepository.save(any(Fatura.class))).thenAnswer(inv -> inv.getArgument(0));
        when(contaRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(conta));
        when(contaRepository.save(any(Conta.class))).thenAnswer(inv -> inv.getArgument(0));
        when(categoriaService.obterOuCriarCategoriaSistema(CategoriaSistema.PAGAMENTO_FATURA))
                .thenReturn(new Categoria());
        when(pagamentoFaturaRepository.save(any(PagamentoFatura.class))).thenAnswer(inv -> {
            PagamentoFatura p = inv.getArgument(0);
            if (p.getId() == null) {
                p.setId(999L);
            }
            return p;
        });
        when(lancamentoRepository.findAllByFaturaId(100L)).thenReturn(List.of(compra1, compra2));
    }

    @Test
    void adiantamentoIntegralEmFaturaAbertaMantemAbertaEApenasAoFecharTransicionaParaPaga() {
        // 1. Pagamento parcial mantém a fatura ABERTA e as compras PENDENTE
        LocalDate dataParcial = LocalDate.of(2026, 10, 26);
        faturaService.pagarFatura(100L, new PagamentoFaturaRequestDTO(
                new BigDecimal("200.00"), 1L, dataParcial, "Parcial"));

        assertEquals(StatusFatura.ABERTA, fatura.getStatus());
        assertEquals(new BigDecimal("300.00"), fatura.getSaldoRestante());
        assertEquals(new BigDecimal("800.00"), conta.getSaldoAtual());
        assertEquals(StatusLancamento.PENDENTE, compra1.getStatus());
        assertNull(compra1.getDataEfetivacao());

        // 2. Adiantamento do saldo restante em fatura ABERTA mantém ABERTA para novas compras do ciclo
        LocalDate dataAdiantamento = LocalDate.of(2026, 10, 30);
        faturaService.pagarFatura(100L, new PagamentoFaturaRequestDTO(
                new BigDecimal("300.00"), 1L, dataAdiantamento, "Adiantamento total"));

        assertEquals(StatusFatura.ABERTA, fatura.getStatus());
        assertEquals(0, fatura.getSaldoRestante().compareTo(BigDecimal.ZERO));
        assertEquals(new BigDecimal("500.00"), conta.getSaldoAtual());
        assertEquals(StatusLancamento.PENDENTE, compra1.getStatus());
        assertNull(compra1.getDataEfetivacao());

        // 3. Ao fechar a fatura 100% adiantada, transiciona direto para PAGA e efetiva as compras
        PagamentoFatura ultimoPagamento = new PagamentoFatura();
        ultimoPagamento.setId(999L);
        ultimoPagamento.setFatura(fatura);
        ultimoPagamento.setContaId(1L);
        ultimoPagamento.setValor(new BigDecimal("300.00"));
        ultimoPagamento.setDataPagamento(dataAdiantamento);
        when(pagamentoFaturaRepository.findFirstByFaturaIdOrderByDataPagamentoDescIdDesc(100L))
                .thenReturn(Optional.of(ultimoPagamento));

        faturaService.fecharFatura(100L);

        assertEquals(StatusFatura.PAGA, fatura.getStatus());
        assertEquals(StatusLancamento.EFETIVADO, compra1.getStatus());
        assertEquals(dataAdiantamento, compra1.getDataEfetivacao());
        assertEquals(StatusLancamento.EFETIVADO, compra2.getStatus());
        assertEquals(dataAdiantamento, compra2.getDataEfetivacao());
    }

    @Test
    void pagamentoQuitacaoEmFaturaFechadaEEstornoAtualizamStatusDasComprasCorretamente() {
        fatura.setStatus(StatusFatura.FECHADA);
        fatura.setValorPago(new BigDecimal("200.00"));
        conta.setSaldoAtual(new BigDecimal("800.00"));

        // 1. Pagamento complementar em fatura FECHADA zera saldo, muda para PAGA e efetiva as compras
        LocalDate dataComplementar = LocalDate.of(2026, 11, 8);
        faturaService.pagarFatura(100L, new PagamentoFaturaRequestDTO(
                new BigDecimal("300.00"), 1L, dataComplementar, "Complementar"));

        assertEquals(StatusFatura.PAGA, fatura.getStatus());
        assertEquals(0, fatura.getSaldoRestante().compareTo(BigDecimal.ZERO));
        assertEquals(new BigDecimal("500.00"), conta.getSaldoAtual());
        assertEquals(StatusLancamento.EFETIVADO, compra1.getStatus());
        assertEquals(dataComplementar, compra1.getDataEfetivacao());
        assertEquals(StatusLancamento.EFETIVADO, compra2.getStatus());
        assertEquals(dataComplementar, compra2.getDataEfetivacao());

        // 2. Estorno devolve a fatura para FECHADA e as compras para PENDENTE
        PagamentoFatura pagamentoComplementar = new PagamentoFatura();
        pagamentoComplementar.setId(999L);
        pagamentoComplementar.setFatura(fatura);
        pagamentoComplementar.setContaId(1L);
        pagamentoComplementar.setValor(new BigDecimal("300.00"));
        pagamentoComplementar.setDataPagamento(dataComplementar);
        when(pagamentoFaturaRepository.findByIdAndFaturaIdForUpdate(999L, 100L))
                .thenReturn(Optional.of(pagamentoComplementar));

        faturaService.estornarPagamento(100L, 999L);

        assertEquals(StatusFatura.FECHADA, fatura.getStatus());
        assertEquals(new BigDecimal("300.00"), fatura.getSaldoRestante());
        assertEquals(new BigDecimal("800.00"), conta.getSaldoAtual());
        assertEquals(StatusLancamento.PENDENTE, compra1.getStatus());
        assertNull(compra1.getDataEfetivacao());
        assertEquals(StatusLancamento.PENDENTE, compra2.getStatus());
        assertNull(compra2.getDataEfetivacao());
    }

    @Test
    void parcelamentoNaoColideNaMesmaFaturaQuandoExisteFaturaIntermediariaFechada() {
        Fatura faturaJanAberta = new Fatura();
        faturaJanAberta.setId(1L);
        faturaJanAberta.setCartao(cartao);
        faturaJanAberta.setMesAno("01/2027");
        faturaJanAberta.setStatus(StatusFatura.ABERTA);

        Fatura faturaFevFechada = new Fatura();
        faturaFevFechada.setId(2L);
        faturaFevFechada.setCartao(cartao);
        faturaFevFechada.setMesAno("02/2027");
        faturaFevFechada.setStatus(StatusFatura.FECHADA);

        Fatura faturaMarAberta = new Fatura();
        faturaMarAberta.setId(3L);
        faturaMarAberta.setCartao(cartao);
        faturaMarAberta.setMesAno("03/2027");
        faturaMarAberta.setStatus(StatusFatura.ABERTA);

        when(faturaRepository.findByCartaoIdAndMesAno(10L, "01/2027")).thenReturn(Optional.of(faturaJanAberta));
        when(faturaRepository.findByCartaoIdAndMesAno(10L, "02/2027")).thenReturn(Optional.of(faturaFevFechada));
        when(faturaRepository.findByCartaoIdAndMesAno(10L, "03/2027")).thenReturn(Optional.of(faturaMarAberta));
        when(faturaRepository.findByCartaoIdAndMesAno(10L, "04/2027")).thenReturn(Optional.empty());

        List<Fatura> faturas = faturaService.obterOuCriarFaturasAbertasParaParcelamento(
                cartao, LocalDate.of(2027, 1, 2), 3);

        assertEquals(3, faturas.size());
        assertEquals("01/2027", faturas.get(0).getMesAno());
        assertEquals("03/2027", faturas.get(1).getMesAno());
        assertEquals("04/2027", faturas.get(2).getMesAno());
    }

    @Test
    void listarDeveRejeitarMesAnoForaDoFormatoMmYyyy() {
        assertThrows(RegraNegocioException.class, () -> faturaService.listar(10L, "2026-12", null));
        assertThrows(RegraNegocioException.class, () -> faturaService.listar(10L, "13/2026", null));
        verify(faturaRepository, never()).listarComFiltros(any(), any(), any());
    }

    @Test
    void fecharFaturaComVencimentoNoPassadoESaldoPendenteMarcaComoVencidaEPermiteQuitacao() {
        fatura.setDataVencimento(LocalDate.now().minusDays(3));

        faturaService.fecharFatura(100L);
        assertEquals(StatusFatura.VENCIDA, fatura.getStatus());

        LocalDate dataPagamento = LocalDate.now();
        faturaService.pagarFatura(100L, new PagamentoFaturaRequestDTO(
                new BigDecimal("500.00"), 1L, dataPagamento, "Quitação em atraso"));

        assertEquals(StatusFatura.PAGA, fatura.getStatus());
        assertEquals(StatusLancamento.EFETIVADO, compra1.getStatus());
        assertEquals(dataPagamento, compra1.getDataEfetivacao());
    }

    @Test
    void atualizarFaturasVencidasDelegaMarcacaoEmLoteParaRepositorio() {
        LocalDate referencia = LocalDate.of(2026, 12, 22);
        when(faturaRepository.marcarFaturasFechadasVencidas(referencia)).thenReturn(2);

        int atualizadas = faturaService.atualizarFaturasVencidas(referencia);

        assertEquals(2, atualizadas);
        verify(faturaRepository).marcarFaturasFechadasVencidas(referencia);
    }
}
