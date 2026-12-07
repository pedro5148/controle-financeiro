package meufinanceiro_api.financeiro.service;

import meufinanceiro_api.faturamento.domain.CartaoCredito;
import meufinanceiro_api.faturamento.domain.Fatura;
import meufinanceiro_api.faturamento.enums.StatusFatura;
import meufinanceiro_api.faturamento.repository.CartaoCreditoRepository;
import meufinanceiro_api.faturamento.repository.FaturaRepository;
import meufinanceiro_api.faturamento.service.FaturaService;
import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.dto.LancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoResponseDTO;
import meufinanceiro_api.financeiro.dto.LancamentoUpdateDTO;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.enums.TipoRecorrencia;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.repository.CategoriaRepository;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

@SpringBootTest
@Testcontainers
@TestPropertySource(properties = {
        "app.recorrencias.executar-ao-iniciar=false",
        "spring.task.scheduling.enabled=false"
})
class LancamentoConversaoCartaoPostgresIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private LancamentoService lancamentoService;

    @MockitoSpyBean
    private FaturaService faturaService;

    @Autowired
    private LancamentoRepository lancamentoRepository;

    @Autowired
    private FaturaRepository faturaRepository;

    @Autowired
    private CartaoCreditoRepository cartaoCreditoRepository;

    @Autowired
    private ContaRepository contaRepository;

    @Autowired
    private CategoriaRepository categoriaRepository;

    private Conta contaMercadoPago;
    private Categoria categoriaAlimentacao;
    private CartaoCredito cartaoCredito;

    @BeforeEach
    void setUp() {
        reset(faturaService);

        lancamentoRepository.deleteAll();
        faturaRepository.deleteAll();
        cartaoCreditoRepository.deleteAll();
        categoriaRepository.deleteAll();
        contaRepository.deleteAll();

        contaMercadoPago = new Conta();
        contaMercadoPago.setNome("Mercado Pago");
        contaMercadoPago.setSaldoInicial(new BigDecimal("100.00"));
        contaMercadoPago.setSaldoAtual(new BigDecimal("100.00"));
        contaMercadoPago.setAtivo(true);
        contaMercadoPago = contaRepository.save(contaMercadoPago);

        categoriaAlimentacao = new Categoria();
        categoriaAlimentacao.setNome("Alimentação");
        categoriaAlimentacao.setAtivo(true);
        categoriaAlimentacao = categoriaRepository.save(categoriaAlimentacao);

        cartaoCredito = new CartaoCredito();
        cartaoCredito.setNome("Cartão Principal");
        cartaoCredito.setLimiteTotal(new BigDecimal("1000.00"));
        cartaoCredito.setDiaFechamento(10);
        cartaoCredito.setDiaVencimento(17);
        cartaoCredito.setContaPadraoId(contaMercadoPago.getId());
        cartaoCredito.setPrincipal(true);
        cartaoCredito.setAtivo(true);
        cartaoCredito = cartaoCreditoRepository.save(cartaoCredito);
    }

    @Test
    void deveConverterDespesaEfetivadaDeCincoEReaisETrintaCentavosEstornandoMercadoPagoEVinculandoFaturaSemDuplicacao() {
        LancamentoResponseDTO criada = lancamentoService.criarLancamentos(new LancamentoRequestDTO(
                TipoLancamento.DESPESA,
                "Padaria",
                new BigDecimal("5.30"),
                null,
                null,
                null,
                contaMercadoPago.getId(),
                null,
                categoriaAlimentacao.getId(),
                null,
                LocalDate.of(2026, 12, 5),
                LocalDate.of(2026, 12, 5),
                LocalDate.of(2026, 12, 5),
                StatusLancamento.EFETIVADO,
                null,
                TipoRecorrencia.NENHUMA,
                null,
                null,
                null,
                null
        )).get(0);

        assertEquals(new BigDecimal("94.70"), contaRepository.findById(contaMercadoPago.getId()).orElseThrow().getSaldoAtual());

        LancamentoUpdateDTO conversaoDto = new LancamentoUpdateDTO(
                TipoLancamento.DESPESA,
                "Padaria",
                new BigDecimal("5.30"),
                null,
                null,
                null,
                null,
                null,
                categoriaAlimentacao.getId(),
                null,
                LocalDate.of(2026, 12, 5),
                null,
                null,
                null,
                "Corrigido para cartão",
                cartaoCredito.getId(),
                null
        );

        LancamentoResponseDTO convertida = lancamentoService.atualizar(criada.id(), conversaoDto, false);

        assertEquals(criada.id(), convertida.id());
        assertEquals(1, lancamentoRepository.count());

        Conta contaAtualizada = contaRepository.findById(contaMercadoPago.getId()).orElseThrow();
        assertEquals(new BigDecimal("100.00"), contaAtualizada.getSaldoAtual());

        Lancamento persistido = lancamentoRepository.findById(criada.id()).orElseThrow();
        assertNull(persistido.getConta());
        assertNull(persistido.getContaDestino());
        assertEquals(StatusLancamento.PENDENTE, persistido.getStatus());
        assertNull(persistido.getDataEfetivacao());
        assertEquals(cartaoCredito.getId(), persistido.getCartaoCreditoId());
        assertNotNull(persistido.getFaturaId());
        assertEquals(LocalDate.of(2026, 12, 17), persistido.getDataVencimento());

        Fatura fatura = faturaRepository.findById(persistido.getFaturaId()).orElseThrow();
        assertEquals("12/2026", fatura.getMesAno());
        assertEquals(StatusFatura.ABERTA, fatura.getStatus());
        assertEquals(new BigDecimal("5.30"), fatura.getValorTotal());
    }

    @Test
    void deveExecutarRollbackCompletoQuandoFalharInclusaoNaFaturaAposEstornoDaConta() {
        LancamentoResponseDTO criada = lancamentoService.criarLancamentos(new LancamentoRequestDTO(
                TipoLancamento.DESPESA,
                "Farmácia",
                new BigDecimal("42.50"),
                null,
                null,
                null,
                contaMercadoPago.getId(),
                null,
                categoriaAlimentacao.getId(),
                null,
                LocalDate.of(2026, 12, 5),
                LocalDate.of(2026, 12, 5),
                LocalDate.of(2026, 12, 5),
                StatusLancamento.EFETIVADO,
                null,
                TipoRecorrencia.NENHUMA,
                null,
                null,
                null,
                null
        )).get(0);

        assertEquals(new BigDecimal("57.50"), contaRepository.findById(contaMercadoPago.getId()).orElseThrow().getSaldoAtual());

        doThrow(new RuntimeException("Falha simulada ao atualizar fatura"))
                .when(faturaService).adicionarValorNaFatura(anyLong(), any(BigDecimal.class));

        LancamentoUpdateDTO conversaoDto = new LancamentoUpdateDTO(
                TipoLancamento.DESPESA,
                "Farmácia",
                new BigDecimal("42.50"),
                null,
                null,
                null,
                null,
                null,
                categoriaAlimentacao.getId(),
                null,
                LocalDate.of(2026, 12, 5),
                null,
                null,
                null,
                null,
                cartaoCredito.getId(),
                null
        );

        assertThrows(RuntimeException.class, () -> lancamentoService.atualizar(criada.id(), conversaoDto, false));

        // Rollback completo: saldo da conta original não foi estornado, lançamento permanece na conta como EFETIVADO e nenhuma fatura foi persistida
        Conta contaPosErro = contaRepository.findById(contaMercadoPago.getId()).orElseThrow();
        assertEquals(new BigDecimal("57.50"), contaPosErro.getSaldoAtual());

        Lancamento lancamentoPosErro = lancamentoRepository.findById(criada.id()).orElseThrow();
        assertNotNull(lancamentoPosErro.getConta());
        assertEquals(contaMercadoPago.getId(), lancamentoPosErro.getConta().getId());
        assertEquals(StatusLancamento.EFETIVADO, lancamentoPosErro.getStatus());
        assertEquals(LocalDate.of(2026, 12, 5), lancamentoPosErro.getDataEfetivacao());
        assertNull(lancamentoPosErro.getCartaoCreditoId());
        assertNull(lancamentoPosErro.getFaturaId());

        List<Fatura> faturas = faturaRepository.findAll();
        assertEquals(0, faturas.size());
    }

    @Test
    void deveBloquearConversaoQuandoFaturaDaCompetenciaJaEstiverPagaNoBanco() {
        Fatura faturaPaga = new Fatura();
        faturaPaga.setCartao(cartaoCredito);
        faturaPaga.setMesAno("12/2026");
        faturaPaga.setValorTotal(new BigDecimal("100.00"));
        faturaPaga.setValorPago(new BigDecimal("100.00"));
        faturaPaga.setStatus(StatusFatura.PAGA);
        faturaPaga.setDataFechamento(LocalDate.of(2026, 12, 10));
        faturaPaga.setDataVencimento(LocalDate.of(2026, 12, 17));
        faturaPaga = faturaRepository.save(faturaPaga);

        LancamentoResponseDTO criada = lancamentoService.criarLancamentos(new LancamentoRequestDTO(
                TipoLancamento.DESPESA,
                "Mercado",
                new BigDecimal("5.30"),
                null,
                null,
                null,
                contaMercadoPago.getId(),
                null,
                categoriaAlimentacao.getId(),
                null,
                LocalDate.of(2026, 12, 5),
                LocalDate.of(2026, 12, 5),
                LocalDate.of(2026, 12, 5),
                StatusLancamento.EFETIVADO,
                null,
                TipoRecorrencia.NENHUMA,
                null,
                null,
                null,
                null
        )).get(0);

        LancamentoUpdateDTO conversaoDto = new LancamentoUpdateDTO(
                TipoLancamento.DESPESA,
                "Mercado",
                new BigDecimal("5.30"),
                null,
                null,
                null,
                null,
                null,
                categoriaAlimentacao.getId(),
                null,
                LocalDate.of(2026, 12, 5),
                null,
                null,
                null,
                null,
                cartaoCredito.getId(),
                null
        );

        assertThrows(RegraNegocioException.class, () -> lancamentoService.atualizar(criada.id(), conversaoDto, false));

        assertEquals(new BigDecimal("94.70"), contaRepository.findById(contaMercadoPago.getId()).orElseThrow().getSaldoAtual());
        assertEquals(new BigDecimal("100.00"), faturaRepository.findById(faturaPaga.getId()).orElseThrow().getValorTotal());
        assertEquals(1, faturaRepository.count());
    }
}
