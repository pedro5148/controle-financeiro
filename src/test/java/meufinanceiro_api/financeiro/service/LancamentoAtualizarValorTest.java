package meufinanceiro_api.financeiro.service;

import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import meufinanceiro_api.faturamento.domain.CartaoCredito;
import meufinanceiro_api.faturamento.domain.Fatura;
import meufinanceiro_api.faturamento.enums.StatusFatura;
import meufinanceiro_api.faturamento.mapper.CartaoCreditoMapper;
import meufinanceiro_api.faturamento.mapper.FaturaMapper;
import meufinanceiro_api.faturamento.mapper.PagamentoFaturaMapper;
import meufinanceiro_api.faturamento.repository.CartaoCreditoRepository;
import meufinanceiro_api.faturamento.repository.FaturaRepository;
import meufinanceiro_api.faturamento.repository.PagamentoFaturaRepository;
import meufinanceiro_api.faturamento.service.CartaoCreditoService;
import meufinanceiro_api.faturamento.service.FaturaService;
import meufinanceiro_api.faturamento.service.FaturamentoConsultaService;
import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.domain.Subcategoria;
import meufinanceiro_api.financeiro.dto.AtualizarValorLancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoResponseDTO;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoAjusteLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.enums.TipoRecorrencia;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.mapper.LancamentoMapper;
import meufinanceiro_api.financeiro.repository.CategoriaRepository;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.SubcategoriaRepository;
import meufinanceiro_api.financeiro.service.strategy.LancamentoCreditoStrategy;
import meufinanceiro_api.financeiro.service.strategy.LancamentoNormalStrategy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LancamentoAtualizarValorTest {

    private final LancamentoRepository lancamentoRepository = mock(LancamentoRepository.class);
    private final ContaRepository contaRepository = mock(ContaRepository.class);
    private final CategoriaRepository categoriaRepository = mock(CategoriaRepository.class);
    private final SubcategoriaRepository subcategoriaRepository = mock(SubcategoriaRepository.class);
    private final LancamentoMapper lancamentoMapper = mock(LancamentoMapper.class);

    private final CartaoCreditoRepository cartaoCreditoRepository = mock(CartaoCreditoRepository.class);
    private final FaturaRepository faturaRepository = mock(FaturaRepository.class);
    private final PagamentoFaturaRepository pagamentoFaturaRepository = mock(PagamentoFaturaRepository.class);
    private final CategoriaService categoriaService = mock(CategoriaService.class);
    private final FaturaMapper faturaMapper = mock(FaturaMapper.class);
    private final PagamentoFaturaMapper pagamentoFaturaMapper = mock(PagamentoFaturaMapper.class);
    private final CartaoCreditoMapper cartaoCreditoMapper = mock(CartaoCreditoMapper.class);

    private final FinanceiroFaturamentoService financeiroFaturamentoService = new FinanceiroFaturamentoService(
            contaRepository,
            categoriaRepository,
            subcategoriaRepository,
            lancamentoRepository,
            categoriaService,
            lancamentoMapper
    );

    private final FaturamentoConsultaService faturamentoConsultaService = new FaturamentoConsultaService(
            cartaoCreditoRepository,
            faturaRepository,
            pagamentoFaturaRepository
    );

    private final CartaoCreditoService cartaoCreditoService = new CartaoCreditoService(
            cartaoCreditoRepository,
            faturaRepository,
            financeiroFaturamentoService,
            cartaoCreditoMapper
    );

    private final FaturaService faturaService = new FaturaService(
            faturaRepository,
            pagamentoFaturaRepository,
            financeiroFaturamentoService,
            faturaMapper,
            pagamentoFaturaMapper
    );

    private final RecorrenciaService recorrenciaService = mock(RecorrenciaService.class);

    private final LancamentoNormalStrategy normalStrategy = new LancamentoNormalStrategy(
            lancamentoRepository,
            contaRepository,
            categoriaRepository,
            subcategoriaRepository,
            lancamentoMapper,
            recorrenciaService
    );

    private final LancamentoCreditoStrategy creditoStrategy = new LancamentoCreditoStrategy(
            lancamentoRepository,
            contaRepository,
            categoriaRepository,
            subcategoriaRepository,
            lancamentoMapper,
            cartaoCreditoService,
            faturaService
    );

    private final LancamentoService service = new LancamentoService(
            lancamentoRepository,
            contaRepository,
            faturamentoConsultaService,
            lancamentoMapper,
            List.of(normalStrategy, creditoStrategy)
    );

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private Conta contaPrincipal;
    private Conta contaDestino;
    private Categoria categoriaAlimentacao;
    private Subcategoria subcategoriaMercado;
    private CartaoCredito cartao;
    private Fatura faturaAberta;

    @BeforeEach
    void setUp() {
        contaPrincipal = spy(new Conta());
        contaPrincipal.setId(1L);
        contaPrincipal.setNome("Conta Corrente");
        contaPrincipal.setSaldoInicial(new BigDecimal("1000.00"));
        contaPrincipal.setSaldoAtual(new BigDecimal("1000.00"));
        contaPrincipal.setAtivo(true);

        contaDestino = spy(new Conta());
        contaDestino.setId(2L);
        contaDestino.setNome("Poupança");
        contaDestino.setSaldoInicial(new BigDecimal("500.00"));
        contaDestino.setSaldoAtual(new BigDecimal("500.00"));
        contaDestino.setAtivo(true);

        categoriaAlimentacao = new Categoria();
        categoriaAlimentacao.setId(10L);
        categoriaAlimentacao.setNome("Alimentação");
        categoriaAlimentacao.setAtivo(true);

        subcategoriaMercado = new Subcategoria();
        subcategoriaMercado.setId(20L);
        subcategoriaMercado.setNome("Mercado");
        subcategoriaMercado.setAtivo(true);
        subcategoriaMercado.setCategoria(categoriaAlimentacao);

        cartao = new CartaoCredito();
        cartao.setId(30L);
        cartao.setNome("Nubank");
        cartao.setLimiteTotal(new BigDecimal("1000.00"));
        cartao.setDiaFechamento(5);
        cartao.setDiaVencimento(12);
        cartao.setContaPadraoId(1L);
        cartao.setAtivo(true);

        faturaAberta = new Fatura();
        faturaAberta.setId(40L);
        faturaAberta.setCartao(cartao);
        faturaAberta.setMesAno("12/2026");
        faturaAberta.setValorTotal(new BigDecimal("300.00"));
        faturaAberta.setValorPago(BigDecimal.ZERO);
        faturaAberta.setStatus(StatusFatura.ABERTA);
        faturaAberta.setDataFechamento(LocalDate.of(2026, 12, 5));
        faturaAberta.setDataVencimento(LocalDate.of(2026, 12, 12));

        when(cartaoCreditoRepository.findById(30L)).thenReturn(Optional.of(cartao));
        when(faturaRepository.findById(40L)).thenReturn(Optional.of(faturaAberta));
        when(faturaRepository.saveAndFlush(any(Fatura.class))).thenAnswer(inv -> inv.getArgument(0));
        when(faturaRepository.somarLimiteUtilizadoPorCartao(30L)).thenAnswer(inv -> faturaAberta.getSaldoRestante());
        when(lancamentoRepository.save(any(Lancamento.class))).thenAnswer(inv -> inv.getArgument(0));

        when(lancamentoMapper.toResponseDTO(any(Lancamento.class))).thenAnswer(inv -> {
            Lancamento entity = inv.getArgument(0);
            return new LancamentoResponseDTO(
                    entity.getId(),
                    entity.getTipo(),
                    entity.getDescricao(),
                    entity.getValor(),
                    entity.getValorOriginal(),
                    entity.getTipoAjuste(),
                    entity.getValorAjuste(),
                    null,
                    null,
                    null,
                    null,
                    entity.getDataLancamento(),
                    entity.getDataVencimento(),
                    entity.getDataEfetivacao(),
                    entity.getStatus(),
                    entity.getObservacoes(),
                    entity.getTipoRecorrencia(),
                    entity.getParcelaAtual(),
                    entity.getTotalParcelas(),
                    entity.getGrupoParcelamentoId(),
                    entity.getRecorrenciaId(),
                    entity.getCompetenciaMensal(),
                    entity.getCartaoCreditoId(),
                    entity.getFaturaId(),
                    entity.getPagamentoFaturaId(),
                    entity.getDocumentoFiscalId(),
                    entity.getValorRecebidoExibicao(),
                    entity.getSaldoRestante()
            );
        });
    }

    @Test
    void deveAtualizarValorDeDespesaPendenteSemAlterarSaldoEPreservandoDemaisCampos() {
        Lancamento despesaPendente = criarLancamentoBase(100L, TipoLancamento.DESPESA, StatusLancamento.PENDENTE, new BigDecimal("150.00"));
        despesaPendente.setValorOriginal(new BigDecimal("150.00"));
        despesaPendente.setTipoAjuste(TipoAjusteLancamento.NENHUM);
        despesaPendente.setValorAjuste(new BigDecimal("0.00"));
        despesaPendente.setObservacoes("Compra semanal");
        despesaPendente.setDocumentoFiscalId(999L);

        when(lancamentoRepository.findById(100L)).thenReturn(Optional.of(despesaPendente));

        LancamentoResponseDTO resposta = service.atualizarValor(100L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("210.50")));

        assertEquals(new BigDecimal("210.50"), resposta.valor());
        assertEquals(new BigDecimal("210.50"), resposta.valorOriginal());
        assertEquals(TipoAjusteLancamento.NENHUM, resposta.tipoAjuste());
        assertEquals(new BigDecimal("0.00"), resposta.valorAjuste());
        assertEquals("Lançamento teste", despesaPendente.getDescricao());
        assertEquals(contaPrincipal, despesaPendente.getConta());
        assertNull(despesaPendente.getContaDestino());
        assertEquals(categoriaAlimentacao, despesaPendente.getCategoria());
        assertEquals(subcategoriaMercado, despesaPendente.getSubcategoria());
        assertEquals(LocalDate.of(2026, 12, 1), despesaPendente.getDataLancamento());
        assertEquals(LocalDate.of(2026, 12, 10), despesaPendente.getDataVencimento());
        assertNull(despesaPendente.getDataEfetivacao());
        assertEquals(StatusLancamento.PENDENTE, despesaPendente.getStatus());
        assertEquals("Compra semanal", despesaPendente.getObservacoes());
        assertEquals(999L, despesaPendente.getDocumentoFiscalId());
        assertEquals(new BigDecimal("1000.00"), contaPrincipal.getSaldoAtual());
        verify(contaPrincipal, never()).debitar(any());
        verify(contaPrincipal, never()).creditar(any());
    }

    @Test
    void deveAtualizarValorDeDespesaEfetivadaRecalculandoSaldoPelaDiferenca() {
        Lancamento despesaEfetivada = criarLancamentoBase(101L, TipoLancamento.DESPESA, StatusLancamento.EFETIVADO, new BigDecimal("100.00"));
        despesaEfetivada.setDataEfetivacao(LocalDate.of(2026, 12, 2));
        despesaEfetivada.setValorOriginal(new BigDecimal("100.00"));
        despesaEfetivada.setTipoAjuste(TipoAjusteLancamento.NENHUM);
        despesaEfetivada.setValorAjuste(new BigDecimal("0.00"));
        contaPrincipal.setSaldoAtual(new BigDecimal("900.00"));

        when(lancamentoRepository.findById(101L)).thenReturn(Optional.of(despesaEfetivada));

        // Aumento de 100.00 -> 140.00 (diferença +40.00 -> debita 40.00)
        LancamentoResponseDTO aumentado = service.atualizarValor(101L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("140.00")));
        assertEquals(new BigDecimal("140.00"), aumentado.valor());
        assertEquals(new BigDecimal("860.00"), contaPrincipal.getSaldoAtual());
        verify(contaPrincipal).debitar(new BigDecimal("40.00"));

        // Redução de 140.00 -> 115.50 (diferença -24.50 -> credita 24.50)
        LancamentoResponseDTO reduzido = service.atualizarValor(101L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("115.50")));
        assertEquals(new BigDecimal("115.50"), reduzido.valor());
        assertEquals(new BigDecimal("884.50"), contaPrincipal.getSaldoAtual());
        verify(contaPrincipal).creditar(new BigDecimal("24.50"));
        assertEquals(LocalDate.of(2026, 12, 2), despesaEfetivada.getDataEfetivacao());
        assertEquals(StatusLancamento.EFETIVADO, despesaEfetivada.getStatus());
    }

    @Test
    void deveAtualizarValorDeReceitaPendenteSemAlterarSaldo() {
        Lancamento receitaPendente = criarLancamentoBase(102L, TipoLancamento.RECEITA, StatusLancamento.PENDENTE, new BigDecimal("500.00"));

        when(lancamentoRepository.findById(102L)).thenReturn(Optional.of(receitaPendente));

        LancamentoResponseDTO resposta = service.atualizarValor(102L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("650.25")));

        assertEquals(new BigDecimal("650.25"), resposta.valor());
        assertNull(resposta.valorOriginal());
        assertNull(resposta.tipoAjuste());
        assertNull(resposta.valorAjuste());
        assertEquals(new BigDecimal("1000.00"), contaPrincipal.getSaldoAtual());
        verify(contaPrincipal, never()).creditar(any());
        verify(contaPrincipal, never()).debitar(any());
    }

    @Test
    void deveAtualizarValorDeReceitaEfetivadaRecalculandoSaldoCorretamente() {
        Lancamento receitaEfetivada = criarLancamentoBase(103L, TipoLancamento.RECEITA, StatusLancamento.EFETIVADO, new BigDecimal("500.00"));
        receitaEfetivada.setDataEfetivacao(LocalDate.of(2026, 12, 2));
        contaPrincipal.setSaldoAtual(new BigDecimal("1500.00"));

        when(lancamentoRepository.findById(103L)).thenReturn(Optional.of(receitaEfetivada));

        // Aumento de 500.00 -> 620.00 (diferença +120.00 -> credita 120.00)
        LancamentoResponseDTO aumentado = service.atualizarValor(103L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("620.00")));
        assertEquals(new BigDecimal("620.00"), aumentado.valor());
        assertEquals(new BigDecimal("1620.00"), contaPrincipal.getSaldoAtual());
        verify(contaPrincipal).creditar(new BigDecimal("120.00"));

        // Redução de 620.00 -> 450.00 (diferença -170.00 -> debita 170.00)
        LancamentoResponseDTO reduzido = service.atualizarValor(103L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("450.00")));
        assertEquals(new BigDecimal("450.00"), reduzido.valor());
        assertEquals(new BigDecimal("1450.00"), contaPrincipal.getSaldoAtual());
        verify(contaPrincipal).debitar(new BigDecimal("170.00"));
    }

    @Test
    void devePreservarDescontoERecalcularValorOriginalEmDespesa() {
        Lancamento despesaComDesconto = criarLancamentoBase(104L, TipoLancamento.DESPESA, StatusLancamento.EFETIVADO, new BigDecimal("90.00"));
        despesaComDesconto.setDataEfetivacao(LocalDate.of(2026, 12, 2));
        despesaComDesconto.setValorOriginal(new BigDecimal("100.00"));
        despesaComDesconto.setTipoAjuste(TipoAjusteLancamento.DESCONTO);
        despesaComDesconto.setValorAjuste(new BigDecimal("10.00"));
        contaPrincipal.setSaldoAtual(new BigDecimal("910.00"));

        when(lancamentoRepository.findById(104L)).thenReturn(Optional.of(despesaComDesconto));

        LancamentoResponseDTO resposta = service.atualizarValor(104L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("210.50")));

        assertEquals(new BigDecimal("210.50"), resposta.valor());
        assertEquals(new BigDecimal("220.50"), resposta.valorOriginal());
        assertEquals(TipoAjusteLancamento.DESCONTO, resposta.tipoAjuste());
        assertEquals(new BigDecimal("10.00"), resposta.valorAjuste());
        // Diferença = 210.50 - 90.00 = +120.50 -> debita 120.50
        assertEquals(new BigDecimal("789.50"), contaPrincipal.getSaldoAtual());
    }

    @Test
    void devePreservarEncargoERecalcularValorOriginalEmDespesa() {
        Lancamento despesaComEncargo = criarLancamentoBase(105L, TipoLancamento.DESPESA, StatusLancamento.PENDENTE, new BigDecimal("115.00"));
        despesaComEncargo.setValorOriginal(new BigDecimal("100.00"));
        despesaComEncargo.setTipoAjuste(TipoAjusteLancamento.ENCARGO);
        despesaComEncargo.setValorAjuste(new BigDecimal("15.00"));

        when(lancamentoRepository.findById(105L)).thenReturn(Optional.of(despesaComEncargo));

        LancamentoResponseDTO resposta = service.atualizarValor(105L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("210.50")));

        assertEquals(new BigDecimal("210.50"), resposta.valor());
        assertEquals(new BigDecimal("195.50"), resposta.valorOriginal());
        assertEquals(TipoAjusteLancamento.ENCARGO, resposta.tipoAjuste());
        assertEquals(new BigDecimal("15.00"), resposta.valorAjuste());
    }

    @Test
    void deveRejeitarNovoValorIncompativelComEncargoOuLimiteDoValorOriginal() {
        // 1) Encargo de 15.00 com novo valor 15.00 (valorOriginal ficaria 0.00) -> rejeitar
        Lancamento despesaComEncargo = criarLancamentoBase(106L, TipoLancamento.DESPESA, StatusLancamento.PENDENTE, new BigDecimal("115.00"));
        despesaComEncargo.setValorOriginal(new BigDecimal("100.00"));
        despesaComEncargo.setTipoAjuste(TipoAjusteLancamento.ENCARGO);
        despesaComEncargo.setValorAjuste(new BigDecimal("15.00"));
        when(lancamentoRepository.findById(106L)).thenReturn(Optional.of(despesaComEncargo));

        assertThrows(RegraNegocioException.class,
                () -> service.atualizarValor(106L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("15.00"))));
        assertThrows(RegraNegocioException.class,
                () -> service.atualizarValor(106L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("10.00"))));
        verify(lancamentoRepository, never()).save(any());

        // 2) Desconto de 10.00 com novo valor no limite máximo -> valorOriginal ultrapassaria 999999999999.99 -> rejeitar
        Lancamento despesaComDesconto = criarLancamentoBase(107L, TipoLancamento.DESPESA, StatusLancamento.PENDENTE, new BigDecimal("90.00"));
        despesaComDesconto.setValorOriginal(new BigDecimal("100.00"));
        despesaComDesconto.setTipoAjuste(TipoAjusteLancamento.DESCONTO);
        despesaComDesconto.setValorAjuste(new BigDecimal("10.00"));
        when(lancamentoRepository.findById(107L)).thenReturn(Optional.of(despesaComDesconto));

        assertThrows(RegraNegocioException.class,
                () -> service.atualizarValor(107L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("999999999995.00"))));
        verify(lancamentoRepository, never()).save(any());
    }

    @Test
    void deveRejeitarValoresInvalidosNoServiceENoDto() {
        Lancamento despesa = criarLancamentoBase(108L, TipoLancamento.DESPESA, StatusLancamento.PENDENTE, new BigDecimal("50.00"));
        when(lancamentoRepository.findById(108L)).thenReturn(Optional.of(despesa));

        assertThrows(RegraNegocioException.class, () -> service.atualizarValor(108L, new AtualizarValorLancamentoRequestDTO(null)));
        assertThrows(RegraNegocioException.class, () -> service.atualizarValor(108L, new AtualizarValorLancamentoRequestDTO(BigDecimal.ZERO)));
        assertThrows(RegraNegocioException.class, () -> service.atualizarValor(108L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("-10.00"))));
        assertThrows(RegraNegocioException.class, () -> service.atualizarValor(108L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("10.123"))));
        assertThrows(RegraNegocioException.class, () -> service.atualizarValor(108L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("1000000000000.00"))));

        // Validações Bean Validation no DTO
        assertFalse(validator.validate(new AtualizarValorLancamentoRequestDTO(null)).isEmpty());
        assertFalse(validator.validate(new AtualizarValorLancamentoRequestDTO(BigDecimal.ZERO)).isEmpty());
        assertFalse(validator.validate(new AtualizarValorLancamentoRequestDTO(new BigDecimal("-1.00"))).isEmpty());
        assertFalse(validator.validate(new AtualizarValorLancamentoRequestDTO(new BigDecimal("10.123"))).isEmpty());
        assertFalse(validator.validate(new AtualizarValorLancamentoRequestDTO(new BigDecimal("1000000000000.00"))).isEmpty());
        Set<ConstraintViolation<AtualizarValorLancamentoRequestDTO>> valido =
                validator.validate(new AtualizarValorLancamentoRequestDTO(new BigDecimal("210.50")));
        assertTrue(valido.isEmpty());
    }

    @Test
    void deveBloquearAtualizacaoDePagamentoDeFatura() {
        Lancamento pagamentoFatura = criarLancamentoBase(109L, TipoLancamento.DESPESA, StatusLancamento.EFETIVADO, new BigDecimal("300.00"));
        pagamentoFatura.setPagamentoFaturaId(77L);

        when(lancamentoRepository.findById(109L)).thenReturn(Optional.of(pagamentoFatura));

        assertThrows(RegraNegocioException.class,
                () -> service.atualizarValor(109L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("350.00"))));
        verify(lancamentoRepository, never()).save(any());
        verify(contaPrincipal, never()).debitar(any());
        verify(contaPrincipal, never()).creditar(any());
    }

    @Test
    void deveAtualizarValorDeCompraNoCartaoEmFaturaAbertaERespeitarRestricoesDeFaturaELimite() {
        Lancamento compraCartao = new Lancamento();
        compraCartao.setId(200L);
        compraCartao.setTipo(TipoLancamento.DESPESA);
        compraCartao.setDescricao("Compra Cartão");
        compraCartao.setValor(new BigDecimal("100.00"));
        compraCartao.setCategoria(categoriaAlimentacao);
        compraCartao.setSubcategoria(subcategoriaMercado);
        compraCartao.setDataLancamento(LocalDate.of(2026, 12, 1));
        compraCartao.setDataVencimento(LocalDate.of(2026, 12, 12));
        compraCartao.setStatus(StatusLancamento.PENDENTE);
        compraCartao.setTipoRecorrencia(TipoRecorrencia.NENHUMA);
        compraCartao.setParcelaAtual(1);
        compraCartao.setTotalParcelas(1);
        compraCartao.setCartaoCreditoId(30L);
        compraCartao.setFaturaId(40L);

        when(lancamentoRepository.findById(200L)).thenReturn(Optional.of(compraCartao));

        // 1) Aumento dentro do limite em fatura aberta: 100.00 -> 150.00 (fatura 300.00 -> 350.00)
        LancamentoResponseDTO atualizado = service.atualizarValor(200L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("150.00")));
        assertEquals(new BigDecimal("150.00"), atualizado.valor());
        assertEquals(new BigDecimal("350.00"), faturaAberta.getValorTotal());
        assertEquals(40L, compraCartao.getFaturaId());

        // 2) Limite insuficiente (limite 1000.00, fatura atual 350.00 -> disponível 650.00; aumento de +700.00 deve falhar)
        assertThrows(RegraNegocioException.class,
                () -> service.atualizarValor(200L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("850.00"))));
        assertEquals(new BigDecimal("350.00"), faturaAberta.getValorTotal());
        assertEquals(new BigDecimal("150.00"), compraCartao.getValor());

        // 3) Redução abaixo do valor já pago na fatura -> deve falhar
        faturaAberta.setValorPago(new BigDecimal("320.00"));
        assertThrows(RegraNegocioException.class,
                () -> service.atualizarValor(200L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("100.00"))));
        assertEquals(new BigDecimal("350.00"), faturaAberta.getValorTotal());
        assertEquals(new BigDecimal("150.00"), compraCartao.getValor());

        // 4) Fatura FECHADA ou PAGA -> deve bloquear
        faturaAberta.setStatus(StatusFatura.FECHADA);
        assertThrows(RegraNegocioException.class,
                () -> service.atualizarValor(200L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("160.00"))));

        faturaAberta.setStatus(StatusFatura.PAGA);
        assertThrows(RegraNegocioException.class,
                () -> service.atualizarValor(200L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("160.00"))));
    }

    @Test
    void naoDevePropagarAlteracaoDeValorParaOutrasParcelasDoGrupo() {
        Lancamento parcela1 = criarLancamentoBase(301L, TipoLancamento.DESPESA, StatusLancamento.PENDENTE, new BigDecimal("100.00"));
        parcela1.setTipoRecorrencia(TipoRecorrencia.PARCELADO);
        parcela1.setParcelaAtual(1);
        parcela1.setTotalParcelas(3);
        parcela1.setGrupoParcelamentoId(301L);

        Lancamento parcela2 = criarLancamentoBase(302L, TipoLancamento.DESPESA, StatusLancamento.PENDENTE, new BigDecimal("100.00"));
        parcela2.setTipoRecorrencia(TipoRecorrencia.PARCELADO);
        parcela2.setParcelaAtual(2);
        parcela2.setTotalParcelas(3);
        parcela2.setGrupoParcelamentoId(301L);

        when(lancamentoRepository.findById(301L)).thenReturn(Optional.of(parcela1));

        LancamentoResponseDTO resposta = service.atualizarValor(301L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("125.00")));

        assertEquals(new BigDecimal("125.00"), resposta.valor());
        assertEquals(new BigDecimal("100.00"), parcela2.getValor());
        assertEquals(1, parcela1.getParcelaAtual());
        assertEquals(3, parcela1.getTotalParcelas());
        assertEquals(301L, parcela1.getGrupoParcelamentoId());
        verify(lancamentoRepository, never()).findByGrupoParcelamentoIdAndStatusAndIdNot(anyLong(), any(), anyLong());
        verify(lancamentoRepository, never()).saveAll(any());
    }

    @Test
    void deveLancarNotFoundQuandoLancamentoNaoExistir() {
        when(lancamentoRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class,
                () -> service.atualizarValor(999L, new AtualizarValorLancamentoRequestDTO(new BigDecimal("50.00"))));
    }

    private Lancamento criarLancamentoBase(Long id, TipoLancamento tipo, StatusLancamento status, BigDecimal valor) {
        Lancamento lancamento = new Lancamento();
        lancamento.setId(id);
        lancamento.setTipo(tipo);
        lancamento.setDescricao("Lançamento teste");
        lancamento.setValor(valor);
        lancamento.setConta(contaPrincipal);
        lancamento.setCategoria(categoriaAlimentacao);
        lancamento.setSubcategoria(subcategoriaMercado);
        lancamento.setDataLancamento(LocalDate.of(2026, 12, 1));
        lancamento.setDataVencimento(LocalDate.of(2026, 12, 10));
        lancamento.setStatus(status);
        lancamento.setTipoRecorrencia(TipoRecorrencia.NENHUMA);
        lancamento.setParcelaAtual(1);
        lancamento.setTotalParcelas(1);
        return lancamento;
    }
}
