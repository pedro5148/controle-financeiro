package meufinanceiro_api.financeiro.service;

import jakarta.persistence.EntityNotFoundException;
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
import meufinanceiro_api.financeiro.dto.LancamentoResponseDTO;
import meufinanceiro_api.financeiro.dto.LancamentoUpdateDTO;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LancamentoConversaoCartaoTest {

    private final LancamentoRepository lancamentoRepository = mock(LancamentoRepository.class);
    private final ContaRepository contaRepository = mock(ContaRepository.class);
    private final CategoriaRepository categoriaRepository = mock(CategoriaRepository.class);
    private final SubcategoriaRepository subcategoriaRepository = mock(SubcategoriaRepository.class);
    private final LancamentoMapper lancamentoMapper = mock(LancamentoMapper.class);
    private final RecorrenciaService recorrenciaService = mock(RecorrenciaService.class);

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

    private final LancamentoService lancamentoService = new LancamentoService(
            lancamentoRepository,
            contaRepository,
            faturamentoConsultaService,
            lancamentoMapper,
            List.of(normalStrategy, creditoStrategy)
    );

    private Conta contaMercadoPago;
    private Categoria categoriaAlimentacao;
    private Subcategoria subcategoriaLanche;
    private CartaoCredito cartaoAtivo;
    private CartaoCredito cartaoInativo;
    private Fatura faturaDezembroAberta;

    @BeforeEach
    void setUp() {
        contaMercadoPago = spy(new Conta());
        contaMercadoPago.setId(1L);
        contaMercadoPago.setNome("Mercado Pago");
        contaMercadoPago.setSaldoInicial(new BigDecimal("100.00"));
        contaMercadoPago.setSaldoAtual(new BigDecimal("94.70"));
        contaMercadoPago.setAtivo(true);

        categoriaAlimentacao = new Categoria();
        categoriaAlimentacao.setId(5L);
        categoriaAlimentacao.setNome("Alimentação");
        categoriaAlimentacao.setAtivo(true);

        subcategoriaLanche = new Subcategoria();
        subcategoriaLanche.setId(50L);
        subcategoriaLanche.setNome("Lanche");
        subcategoriaLanche.setAtivo(true);
        subcategoriaLanche.setCategoria(categoriaAlimentacao);

        // Cartão com fechamento dia 10 e vencimento dia 17
        cartaoAtivo = new CartaoCredito();
        cartaoAtivo.setId(10L);
        cartaoAtivo.setNome("Nubank");
        cartaoAtivo.setLimiteTotal(new BigDecimal("1000.00"));
        cartaoAtivo.setDiaFechamento(10);
        cartaoAtivo.setDiaVencimento(17);
        cartaoAtivo.setContaPadraoId(1L);
        cartaoAtivo.setAtivo(true);

        cartaoInativo = new CartaoCredito();
        cartaoInativo.setId(11L);
        cartaoInativo.setNome("Cartão Antigo");
        cartaoInativo.setLimiteTotal(new BigDecimal("500.00"));
        cartaoInativo.setDiaFechamento(10);
        cartaoInativo.setDiaVencimento(17);
        cartaoInativo.setContaPadraoId(1L);
        cartaoInativo.setAtivo(false);

        faturaDezembroAberta = new Fatura();
        faturaDezembroAberta.setId(100L);
        faturaDezembroAberta.setCartao(cartaoAtivo);
        faturaDezembroAberta.setMesAno("12/2026");
        faturaDezembroAberta.setValorTotal(new BigDecimal("50.00"));
        faturaDezembroAberta.setValorPago(BigDecimal.ZERO);
        faturaDezembroAberta.setStatus(StatusFatura.ABERTA);
        faturaDezembroAberta.setDataFechamento(LocalDate.of(2026, 12, 10));
        faturaDezembroAberta.setDataVencimento(LocalDate.of(2026, 12, 17));

        when(contaRepository.findById(1L)).thenReturn(Optional.of(contaMercadoPago));
        when(contaRepository.save(any(Conta.class))).thenAnswer(inv -> inv.getArgument(0));
        when(categoriaRepository.findById(5L)).thenReturn(Optional.of(categoriaAlimentacao));
        when(subcategoriaRepository.findById(50L)).thenReturn(Optional.of(subcategoriaLanche));

        when(cartaoCreditoRepository.findById(10L)).thenReturn(Optional.of(cartaoAtivo));
        when(cartaoCreditoRepository.findById(11L)).thenReturn(Optional.of(cartaoInativo));
        when(cartaoCreditoRepository.findById(999L)).thenReturn(Optional.empty());

        when(faturaRepository.findById(100L)).thenReturn(Optional.of(faturaDezembroAberta));
        when(faturaRepository.findByCartaoIdAndMesAno(10L, "12/2026")).thenReturn(Optional.of(faturaDezembroAberta));
        when(faturaRepository.save(any(Fatura.class))).thenAnswer(inv -> {
            Fatura f = inv.getArgument(0);
            if (f.getId() == null) {
                f.setId(200L);
            }
            when(faturaRepository.findById(f.getId())).thenReturn(Optional.of(f));
            return f;
        });
        when(faturaRepository.saveAndFlush(any(Fatura.class))).thenAnswer(inv -> inv.getArgument(0));
        when(faturaRepository.somarLimiteUtilizadoPorCartao(10L)).thenAnswer(inv -> faturaDezembroAberta.getSaldoRestante());

        when(lancamentoRepository.save(any(Lancamento.class))).thenAnswer(inv -> inv.getArgument(0));

        doAnswer(inv -> {
            LancamentoUpdateDTO dto = inv.getArgument(0);
            Lancamento entity = inv.getArgument(1);
            entity.setTipo(dto.tipo());
            entity.setDescricao(dto.descricao());
            entity.setValor(dto.valor());
            entity.setValorOriginal(dto.valorOriginal());
            entity.setTipoAjuste(dto.tipoAjuste());
            entity.setValorAjuste(dto.valorAjuste());
            entity.setDataLancamento(dto.dataLancamento());
            entity.setDataVencimento(dto.dataVencimento());
            entity.setDataEfetivacao(dto.dataEfetivacao());
            entity.setStatus(dto.status());
            entity.setObservacoes(dto.observacoes());
            entity.setCartaoCreditoId(dto.cartaoCreditoId());
            entity.setDocumentoFiscalId(dto.documentoFiscalId());
            return null;
        }).when(lancamentoMapper).atualizarEntidade(any(LancamentoUpdateDTO.class), any(Lancamento.class));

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
    void deveConverterDespesaEfetivadaParaCartaoEstornandoContaOriginalEMantendoMesmoId() {
        Lancamento despesaEfetivada = criarDespesaComum(
                501L,
                new BigDecimal("5.30"),
                StatusLancamento.EFETIVADO,
                LocalDate.of(2026, 12, 5)
        );
        when(lancamentoRepository.findById(501L)).thenReturn(Optional.of(despesaEfetivada));

        LancamentoUpdateDTO dto = criarUpdateParaCartao(
                new BigDecimal("5.30"),
                new BigDecimal("5.30"),
                TipoAjusteLancamento.NENHUM,
                new BigDecimal("0.00"),
                LocalDate.of(2026, 12, 5),
                cartaoAtivo.getId()
        );

        LancamentoResponseDTO response = lancamentoService.atualizar(501L, dto, false);

        assertEquals(501L, response.id());
        assertEquals(new BigDecimal("100.00"), contaMercadoPago.getSaldoAtual());
        verify(contaMercadoPago).creditar(new BigDecimal("5.30"));

        assertNull(despesaEfetivada.getConta());
        assertNull(despesaEfetivada.getContaDestino());
        assertEquals(StatusLancamento.PENDENTE, despesaEfetivada.getStatus());
        assertNull(despesaEfetivada.getDataEfetivacao());
        assertEquals(cartaoAtivo.getId(), despesaEfetivada.getCartaoCreditoId());
        assertEquals(faturaDezembroAberta.getId(), despesaEfetivada.getFaturaId());
        assertEquals(LocalDate.of(2026, 12, 17), despesaEfetivada.getDataVencimento());
        assertEquals(new BigDecimal("5.30"), despesaEfetivada.getValor());
        assertNull(despesaEfetivada.getValorOriginal());
        assertNull(despesaEfetivada.getTipoAjuste());
        assertNull(despesaEfetivada.getValorAjuste());
        assertEquals(new BigDecimal("55.30"), faturaDezembroAberta.getValorTotal());
    }

    @Test
    void deveConverterDespesaPendenteParaCartaoSemMovimentarSaldoDaContaECriarFaturaQuandoNaoExistir() {
        contaMercadoPago.setSaldoAtual(new BigDecimal("100.00"));
        Lancamento despesaPendente = criarDespesaComum(
                502L,
                new BigDecimal("35.00"),
                StatusLancamento.PENDENTE,
                LocalDate.of(2026, 12, 12) // após fechamento dia 10 -> competência 01/2027
        );
        when(lancamentoRepository.findById(502L)).thenReturn(Optional.of(despesaPendente));
        when(faturaRepository.findByCartaoIdAndMesAno(10L, "01/2027")).thenReturn(Optional.empty());

        LancamentoUpdateDTO dto = criarUpdateParaCartao(
                new BigDecimal("35.00"),
                null,
                null,
                null,
                LocalDate.of(2026, 12, 12),
                cartaoAtivo.getId()
        );

        LancamentoResponseDTO response = lancamentoService.atualizar(502L, dto, false);

        assertEquals(502L, response.id());
        assertEquals(new BigDecimal("100.00"), contaMercadoPago.getSaldoAtual());
        verify(contaMercadoPago, never()).creditar(any());
        verify(contaMercadoPago, never()).debitar(any());

        assertNull(despesaPendente.getConta());
        assertNull(despesaPendente.getContaDestino());
        assertEquals(StatusLancamento.PENDENTE, despesaPendente.getStatus());
        assertNull(despesaPendente.getDataEfetivacao());
        assertEquals(200L, despesaPendente.getFaturaId());
        assertEquals(LocalDate.of(2027, 1, 17), despesaPendente.getDataVencimento());
    }

    @Test
    void deveRejeitarConversaoParaCartaoInexistenteOuInativoSemAlterarSaldo() {
        Lancamento despesaEfetivada = criarDespesaComum(
                503L,
                new BigDecimal("5.30"),
                StatusLancamento.EFETIVADO,
                LocalDate.of(2026, 12, 5)
        );
        when(lancamentoRepository.findById(503L)).thenReturn(Optional.of(despesaEfetivada));

        LancamentoUpdateDTO cartaoInexistenteDto = criarUpdateParaCartao(
                new BigDecimal("5.30"), null, null, null, LocalDate.of(2026, 12, 5), 999L
        );
        assertThrows(EntityNotFoundException.class, () -> lancamentoService.atualizar(503L, cartaoInexistenteDto, false));

        LancamentoUpdateDTO cartaoInativoDto = criarUpdateParaCartao(
                new BigDecimal("5.30"), null, null, null, LocalDate.of(2026, 12, 5), cartaoInativo.getId()
        );
        assertThrows(RegraNegocioException.class, () -> lancamentoService.atualizar(503L, cartaoInativoDto, false));

        assertEquals(new BigDecimal("94.70"), contaMercadoPago.getSaldoAtual());
        verify(contaMercadoPago, never()).creditar(any());
        verify(lancamentoRepository, never()).save(any());
    }

    @Test
    void deveRejeitarConversaoQuandoLimiteDoCartaoForInsuficiente() {
        cartaoAtivo.setLimiteTotal(new BigDecimal("55.00")); // utilizado = 50.00, disponível = 5.00
        Lancamento despesaEfetivada = criarDespesaComum(
                504L,
                new BigDecimal("5.30"),
                StatusLancamento.EFETIVADO,
                LocalDate.of(2026, 12, 5)
        );
        when(lancamentoRepository.findById(504L)).thenReturn(Optional.of(despesaEfetivada));

        LancamentoUpdateDTO dto = criarUpdateParaCartao(
                new BigDecimal("5.30"), null, null, null, LocalDate.of(2026, 12, 5), cartaoAtivo.getId()
        );

        RegraNegocioException ex = assertThrows(
                RegraNegocioException.class,
                () -> lancamentoService.atualizar(504L, dto, false)
        );
        assertTrue(ex.getMessage().contains("Limite insuficiente"));
        assertEquals(new BigDecimal("94.70"), contaMercadoPago.getSaldoAtual());
        assertEquals(new BigDecimal("50.00"), faturaDezembroAberta.getValorTotal());
        verify(lancamentoRepository, never()).save(any());
    }

    @Test
    void deveRejeitarConversaoQuandoFaturaDaCompetenciaEstiverPagaOuFechada() {
        faturaDezembroAberta.setStatus(StatusFatura.PAGA);
        faturaDezembroAberta.setValorPago(new BigDecimal("50.00"));

        Lancamento despesaEfetivada = criarDespesaComum(
                505L,
                new BigDecimal("5.30"),
                StatusLancamento.EFETIVADO,
                LocalDate.of(2026, 12, 5)
        );
        when(lancamentoRepository.findById(505L)).thenReturn(Optional.of(despesaEfetivada));

        LancamentoUpdateDTO dto = criarUpdateParaCartao(
                new BigDecimal("5.30"), null, null, null, LocalDate.of(2026, 12, 5), cartaoAtivo.getId()
        );

        RegraNegocioException exPaga = assertThrows(
                RegraNegocioException.class,
                () -> lancamentoService.atualizar(505L, dto, false)
        );
        assertTrue(exPaga.getMessage().contains("PAGA"));

        faturaDezembroAberta.setStatus(StatusFatura.FECHADA);
        faturaDezembroAberta.setValorPago(BigDecimal.ZERO);

        RegraNegocioException exFechada = assertThrows(
                RegraNegocioException.class,
                () -> lancamentoService.atualizar(505L, dto, false)
        );
        assertTrue(exFechada.getMessage().contains("FECHADA"));

        assertEquals(new BigDecimal("94.70"), contaMercadoPago.getSaldoAtual());
        assertEquals(new BigDecimal("50.00"), faturaDezembroAberta.getValorTotal());
        verify(lancamentoRepository, never()).save(any());
    }

    @Test
    void deveRejeitarDescontoOuEncargoEDivergenciaDeValorOriginalNaConversao() {
        Lancamento despesaComDesconto = criarDespesaComum(
                506L,
                new BigDecimal("90.00"),
                StatusLancamento.EFETIVADO,
                LocalDate.of(2026, 12, 5)
        );
        despesaComDesconto.setValorOriginal(new BigDecimal("100.00"));
        despesaComDesconto.setTipoAjuste(TipoAjusteLancamento.DESCONTO);
        despesaComDesconto.setValorAjuste(new BigDecimal("10.00"));
        when(lancamentoRepository.findById(506L)).thenReturn(Optional.of(despesaComDesconto));

        LancamentoUpdateDTO dtoComDesconto = criarUpdateParaCartao(
                new BigDecimal("90.00"),
                new BigDecimal("100.00"),
                TipoAjusteLancamento.DESCONTO,
                new BigDecimal("10.00"),
                LocalDate.of(2026, 12, 5),
                cartaoAtivo.getId()
        );
        assertThrows(RegraNegocioException.class, () -> lancamentoService.atualizar(506L, dtoComDesconto, false));

        LancamentoUpdateDTO dtoComValorOriginalDivergente = criarUpdateParaCartao(
                new BigDecimal("90.00"),
                new BigDecimal("100.00"),
                TipoAjusteLancamento.NENHUM,
                BigDecimal.ZERO,
                LocalDate.of(2026, 12, 5),
                cartaoAtivo.getId()
        );
        assertThrows(RegraNegocioException.class, () -> lancamentoService.atualizar(506L, dtoComValorOriginalDivergente, false));

        // Confirmando explicitamente o valor final sem ajuste -> deve converter usando R$ 90,00
        LancamentoUpdateDTO dtoConfirmado = criarUpdateParaCartao(
                new BigDecimal("90.00"),
                null,
                null,
                null,
                LocalDate.of(2026, 12, 5),
                cartaoAtivo.getId()
        );
        LancamentoResponseDTO response = lancamentoService.atualizar(506L, dtoConfirmado, false);

        assertEquals(new BigDecimal("90.00"), response.valor());
        assertNull(response.valorOriginal());
        assertNull(response.tipoAjuste());
        assertNull(response.valorAjuste());
        verify(contaMercadoPago).creditar(new BigDecimal("90.00"));
        assertEquals(new BigDecimal("140.00"), faturaDezembroAberta.getValorTotal());
    }

    @Test
    void deveRejeitarConversaoDeDespesaParceladaERecorrenteComMensagemClara() {
        Lancamento parcelada = criarDespesaComum(
                507L,
                new BigDecimal("50.00"),
                StatusLancamento.PENDENTE,
                LocalDate.of(2026, 12, 5)
        );
        parcelada.setTipoRecorrencia(TipoRecorrencia.PARCELADO);
        parcelada.setParcelaAtual(1);
        parcelada.setTotalParcelas(3);
        parcelada.setGrupoParcelamentoId(507L);
        when(lancamentoRepository.findById(507L)).thenReturn(Optional.of(parcelada));

        LancamentoUpdateDTO dto = criarUpdateParaCartao(
                new BigDecimal("50.00"), null, null, null, LocalDate.of(2026, 12, 5), cartaoAtivo.getId()
        );

        RegraNegocioException exParcelada = assertThrows(
                RegraNegocioException.class,
                () -> lancamentoService.atualizar(507L, dto, false)
        );
        assertTrue(exParcelada.getMessage().toLowerCase().contains("parcelad"));

        Lancamento recorrente = criarDespesaComum(
                508L,
                new BigDecimal("50.00"),
                StatusLancamento.PENDENTE,
                LocalDate.of(2026, 12, 5)
        );
        recorrente.setTipoRecorrencia(TipoRecorrencia.FIXO_MENSAL);
        recorrente.setRecorrenciaId(77L);
        recorrente.setCompetenciaMensal("2026-12");
        when(lancamentoRepository.findById(508L)).thenReturn(Optional.of(recorrente));

        RegraNegocioException exRecorrente = assertThrows(
                RegraNegocioException.class,
                () -> lancamentoService.atualizar(508L, dto, false)
        );
        assertTrue(exRecorrente.getMessage().toLowerCase().contains("fixas mensais"));
    }

    @Test
    void deveRejeitarConversaoDeReceitaEConversaoInversaDeCartaoParaConta() {
        Lancamento receita = criarDespesaComum(
                509L,
                new BigDecimal("50.00"),
                StatusLancamento.PENDENTE,
                LocalDate.of(2026, 12, 5)
        );
        receita.setTipo(TipoLancamento.RECEITA);
        when(lancamentoRepository.findById(509L)).thenReturn(Optional.of(receita));

        LancamentoUpdateDTO dtoCartao = criarUpdateParaCartao(
                new BigDecimal("50.00"), null, null, null, LocalDate.of(2026, 12, 5), cartaoAtivo.getId()
        );
        assertThrows(RegraNegocioException.class, () -> lancamentoService.atualizar(509L, dtoCartao, false));

        Lancamento despesaCartao = new Lancamento();
        despesaCartao.setId(510L);
        despesaCartao.setTipo(TipoLancamento.DESPESA);
        despesaCartao.setDescricao("Compra cartão");
        despesaCartao.setValor(new BigDecimal("25.00"));
        despesaCartao.setCategoria(categoriaAlimentacao);
        despesaCartao.setDataLancamento(LocalDate.of(2026, 12, 5));
        despesaCartao.setDataVencimento(LocalDate.of(2026, 12, 17));
        despesaCartao.setStatus(StatusLancamento.PENDENTE);
        despesaCartao.setCartaoCreditoId(cartaoAtivo.getId());
        despesaCartao.setFaturaId(faturaDezembroAberta.getId());
        when(lancamentoRepository.findById(510L)).thenReturn(Optional.of(despesaCartao));

        LancamentoUpdateDTO dtoConta = new LancamentoUpdateDTO(
                TipoLancamento.DESPESA,
                "Compra cartão",
                new BigDecimal("25.00"),
                null,
                null,
                null,
                contaMercadoPago.getId(),
                null,
                categoriaAlimentacao.getId(),
                null,
                LocalDate.of(2026, 12, 5),
                LocalDate.of(2026, 12, 5),
                null,
                StatusLancamento.PENDENTE,
                null,
                null,
                null
        );
        assertThrows(RegraNegocioException.class, () -> lancamentoService.atualizar(510L, dtoConta, false));
    }

    private Lancamento criarDespesaComum(Long id, BigDecimal valor, StatusLancamento status, LocalDate data) {
        Lancamento lancamento = new Lancamento();
        lancamento.setId(id);
        lancamento.setTipo(TipoLancamento.DESPESA);
        lancamento.setDescricao("Café");
        lancamento.setValor(valor);
        lancamento.setValorOriginal(valor);
        lancamento.setTipoAjuste(TipoAjusteLancamento.NENHUM);
        lancamento.setValorAjuste(new BigDecimal("0.00"));
        lancamento.setConta(contaMercadoPago);
        lancamento.setCategoria(categoriaAlimentacao);
        lancamento.setSubcategoria(subcategoriaLanche);
        lancamento.setDataLancamento(data);
        lancamento.setDataVencimento(data);
        lancamento.setDataEfetivacao(status == StatusLancamento.EFETIVADO ? data : null);
        lancamento.setStatus(status);
        lancamento.setTipoRecorrencia(TipoRecorrencia.NENHUMA);
        lancamento.setParcelaAtual(1);
        lancamento.setTotalParcelas(1);
        return lancamento;
    }

    private LancamentoUpdateDTO criarUpdateParaCartao(
            BigDecimal valor,
            BigDecimal valorOriginal,
            TipoAjusteLancamento tipoAjuste,
            BigDecimal valorAjuste,
            LocalDate dataLancamento,
            Long cartaoCreditoId) {
        return new LancamentoUpdateDTO(
                TipoLancamento.DESPESA,
                "Café",
                valor,
                valorOriginal,
                tipoAjuste,
                valorAjuste,
                null,
                null,
                categoriaAlimentacao.getId(),
                subcategoriaLanche.getId(),
                dataLancamento,
                null,
                null,
                null,
                "Convertido para cartão",
                cartaoCreditoId,
                null
        );
    }
}
