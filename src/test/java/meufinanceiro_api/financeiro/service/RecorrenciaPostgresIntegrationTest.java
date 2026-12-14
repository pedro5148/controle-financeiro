package meufinanceiro_api.financeiro.service;

import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.domain.Recorrencia;
import meufinanceiro_api.financeiro.dto.EncerrarRecorrenciaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaResponseDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaUpdateDTO;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.repository.CategoriaRepository;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.RecebimentoReceitaAuditoriaRepository;
import meufinanceiro_api.financeiro.repository.RecebimentoReceitaRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaExcecaoRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaVigenciaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

@SpringBootTest
@Testcontainers
@Import(RecorrenciaPostgresIntegrationTest.ClockTestConfig.class)
@TestPropertySource(properties = {
        "app.recorrencias.executar-ao-iniciar=false",
        "spring.task.scheduling.enabled=false"
})
class RecorrenciaPostgresIntegrationTest {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockTestConfig {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(LocalDate.of(2026, 1, 10));
        }
    }

    @Autowired
    private MutableClock clock;

    @Autowired
    private RecorrenciaService recorrenciaService;

    @MockitoSpyBean
    private RecorrenciaGeradorService geradorService;

    @Autowired
    private LancamentoService lancamentoService;

    @Autowired
    private RecebimentoReceitaService recebimentoReceitaService;

    @Autowired
    private ContaRepository contaRepository;

    @Autowired
    private CategoriaRepository categoriaRepository;

    @Autowired
    private LancamentoRepository lancamentoRepository;

    @Autowired
    private RecebimentoReceitaRepository recebimentoReceitaRepository;

    @Autowired
    private RecebimentoReceitaAuditoriaRepository auditoriaRepository;

    @Autowired
    private RecorrenciaRepository recorrenciaRepository;

    @Autowired
    private RecorrenciaVigenciaRepository vigenciaRepository;

    @Autowired
    private RecorrenciaExcecaoRepository excecaoRepository;

    private Conta conta;
    private Categoria categoria;

    @BeforeEach
    void setUp() {
        reset(geradorService);
        clock.setDate(LocalDate.of(2026, 1, 10));

        auditoriaRepository.deleteAll();
        recebimentoReceitaRepository.deleteAll();
        lancamentoRepository.deleteAll();
        excecaoRepository.deleteAll();
        vigenciaRepository.deleteAll();
        recorrenciaRepository.deleteAll();
        categoriaRepository.deleteAll();
        contaRepository.deleteAll();

        conta = new Conta();
        conta.setNome("Conta Integração");
        conta.setSaldoInicial(new BigDecimal("10000.00"));
        conta.setSaldoAtual(new BigDecimal("10000.00"));
        conta.setAtivo(true);
        conta = contaRepository.saveAndFlush(conta);

        categoria = new Categoria();
        categoria.setNome("Categoria Integração");
        categoria.setAtivo(true);
        categoria = categoriaRepository.saveAndFlush(categoria);
    }

    @Test
    void deveAplicarReajusteFuturoAlemDaJanelaSemAnteciparValoresNoPostgres() {
        RecorrenciaResponseDTO criada = recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.DESPESA,
                "Aluguel",
                new BigDecimal("100.00"),
                conta.getId(),
                categoria.getId(),
                null,
                "Valor inicial",
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2026, 1, 15),
                15,
                false,
                null
        ));

        recorrenciaService.atualizarAPartirDeCompetencia(
                criada.id(),
                new RecorrenciaUpdateDTO(
                        "2027-03",
                        "Aluguel Reajustado",
                        new BigDecimal("150.00"),
                        conta.getId(),
                        categoria.getId(),
                        null,
                        "Reajuste 2027",
                        15
                )
        );

        clock.setDate(LocalDate.of(2026, 5, 10));
        int gerados = recorrenciaService.renovarJanelasAtivas();
        assertEquals(4, gerados);

        Map<String, Lancamento> porCompetencia = lancamentoRepository.findAll().stream()
                .filter(l -> criada.id().equals(l.getRecorrenciaId()))
                .collect(Collectors.toMap(Lancamento::getCompetenciaMensal, l -> l));

        assertEquals(16, porCompetencia.size());
        assertEquals(0, new BigDecimal("100.00").compareTo(porCompetencia.get("2027-01").getValor()));
        assertEquals(0, new BigDecimal("100.00").compareTo(porCompetencia.get("2027-02").getValor()));
        assertEquals(0, new BigDecimal("150.00").compareTo(porCompetencia.get("2027-03").getValor()));
        assertEquals(0, new BigDecimal("150.00").compareTo(porCompetencia.get("2027-04").getValor()));
    }

    @Test
    void deveGerarRenovarReajustarEEncerrarReceitaFixaPreservandoRecebimentosParciaisNoPostgres() {
        RecorrenciaResponseDTO salario = recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.RECEITA,
                "Salário",
                new BigDecimal("6000.00"),
                conta.getId(),
                categoria.getId(),
                null,
                "Salário mensal",
                LocalDate.of(2026, 1, 31),
                LocalDate.of(2026, 1, 31),
                31,
                true,
                LocalDate.of(2026, 1, 31)
        ));

        assertEquals(TipoLancamento.RECEITA, salario.tipo());
        // Primeiro mês recebido: saldo creditado uma única vez (10000 + 6000 = 16000)
        assertEquals(0, new BigDecimal("16000.00").compareTo(
                contaRepository.findById(conta.getId()).orElseThrow().getSaldoAtual()));

        Map<String, Lancamento> iniciais = lancamentoRepository.findAll().stream()
                .filter(l -> salario.id().equals(l.getRecorrenciaId()))
                .collect(Collectors.toMap(Lancamento::getCompetenciaMensal, l -> l));

        assertEquals(12, iniciais.size());
        assertEquals(LocalDate.of(2026, 2, 28), iniciais.get("2026-02").getDataVencimento());
        assertEquals(LocalDate.of(2026, 4, 30), iniciais.get("2026-04").getDataVencimento());
        assertEquals(StatusLancamento.EFETIVADO, iniciais.get("2026-01").getStatus());
        assertEquals(StatusLancamento.PENDENTE, iniciais.get("2026-02").getStatus());

        // Recebimento parcial em 2026-03 (status permanece PENDENTE, valorRecebido = 2500)
        Long idMarco = iniciais.get("2026-03").getId();
        recebimentoReceitaService.registrarRecebimento(
                idMarco,
                new RecebimentoReceitaRequestDTO(
                        new BigDecimal("2500.00"),
                        conta.getId(),
                        LocalDate.of(2026, 3, 15),
                        "Adiantamento",
                        false
                )
        );

        // Reajuste a partir de 2026-03: 2026-03 (parcialmente recebido) deve ser preservado; 2026-04+ reajustado
        recorrenciaService.atualizarAPartirDeCompetencia(
                salario.id(),
                new RecorrenciaUpdateDTO(
                        "2026-03",
                        "Salário Reajustado",
                        new BigDecimal("7200.00"),
                        conta.getId(),
                        categoria.getId(),
                        null,
                        "Reajuste 2026",
                        31
                )
        );

        Lancamento marcoPosReajuste = lancamentoRepository.findById(idMarco).orElseThrow();
        assertEquals("Salário", marcoPosReajuste.getDescricao());
        assertEquals(0, new BigDecimal("6000.00").compareTo(marcoPosReajuste.getValor()));
        assertEquals(0, new BigDecimal("2500.00").compareTo(marcoPosReajuste.getValorRecebidoSeguro()));

        Lancamento abrilPosReajuste = lancamentoRepository.findById(iniciais.get("2026-04").getId()).orElseThrow();
        assertEquals("Salário Reajustado", abrilPosReajuste.getDescricao());
        assertEquals(0, new BigDecimal("7200.00").compareTo(abrilPosReajuste.getValor()));

        // Renovação nativa com INSERT ... ON CONFLICT gera 2027-01 como RECEITA com o valor reajustado
        clock.setDate(LocalDate.of(2026, 2, 1));
        assertEquals(1, recorrenciaService.renovarJanelasAtivas());
        assertEquals(0, recorrenciaService.renovarJanelasAtivas());

        Lancamento jan2027 = lancamentoRepository.findAll().stream()
                .filter(l -> salario.id().equals(l.getRecorrenciaId()) && "2027-01".equals(l.getCompetenciaMensal()))
                .findFirst()
                .orElseThrow();
        assertEquals(TipoLancamento.RECEITA, jan2027.getTipo());
        assertEquals(StatusLancamento.PENDENTE, jan2027.getStatus());
        assertEquals(0, new BigDecimal("7200.00").compareTo(jan2027.getValor()));

        // Encerramento a partir de 2026-03 com cancelarPendentes=true preserva 2026-03 (parcialmente recebido) e remove 2026-04+
        RecorrenciaResponseDTO encerrada = recorrenciaService.encerrar(
                salario.id(),
                new EncerrarRecorrenciaRequestDTO("2026-03", true)
        );
        assertFalse(encerrada.ativo());

        Map<String, Lancamento> restantes = lancamentoRepository.findAll().stream()
                .filter(l -> salario.id().equals(l.getRecorrenciaId()))
                .collect(Collectors.toMap(Lancamento::getCompetenciaMensal, l -> l));

        assertEquals(3, restantes.size());
        assertTrue(restantes.containsKey("2026-01"));
        assertTrue(restantes.containsKey("2026-02"));
        assertTrue(restantes.containsKey("2026-03"));
        assertEquals(1, recebimentoReceitaRepository.findAllByLancamentoIdOrderByDataRecebimentoDescIdDesc(idMarco).size());
    }

    @Test
    void deveRespeitarEncerramentoFuturoAlemDaJanelaPreservandoEfetivadosEExcluidosNoPostgres() {
        RecorrenciaResponseDTO criada = recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.DESPESA,
                "Internet",
                new BigDecimal("120.00"),
                conta.getId(),
                categoria.getId(),
                null,
                null,
                LocalDate.of(2026, 1, 10),
                LocalDate.of(2026, 1, 10),
                10,
                true,
                LocalDate.of(2026, 1, 10)
        ));

        Lancamento maio = lancamentoRepository.findAll().stream()
                .filter(l -> "2026-05".equals(l.getCompetenciaMensal()))
                .findFirst()
                .orElseThrow();
        lancamentoService.excluir(maio.getId(), false, false);

        assertDoesNotThrow(() -> recorrenciaService.registrarExcecaoCompetencia(criada.id(), "2026-05"));

        RecorrenciaResponseDTO encerramento = recorrenciaService.encerrar(
                criada.id(),
                new EncerrarRecorrenciaRequestDTO("2027-03", true)
        );
        assertTrue(encerramento.ativo());

        clock.setDate(LocalDate.of(2026, 6, 1));
        int gerados = recorrenciaService.renovarJanelasAtivas();
        assertEquals(2, gerados);

        Recorrencia regraFinal = recorrenciaRepository.findById(criada.id()).orElseThrow();
        assertFalse(regraFinal.isAtivo());

        Map<String, Lancamento> porCompetencia = lancamentoRepository.findAll().stream()
                .filter(l -> criada.id().equals(l.getRecorrenciaId()))
                .collect(Collectors.toMap(Lancamento::getCompetenciaMensal, l -> l));

        assertEquals(StatusLancamento.EFETIVADO, porCompetencia.get("2026-01").getStatus());
        assertFalse(porCompetencia.containsKey("2026-05"));
        assertTrue(porCompetencia.containsKey("2027-01"));
        assertTrue(porCompetencia.containsKey("2027-02"));
        assertFalse(porCompetencia.containsKey("2027-03"));
    }

    @Test
    void deveExecutarGeracaoConcorrenteSemDuplicacaoESemFalhaNoCommitNoPostgres() throws Exception {
        RecorrenciaResponseDTO criada = recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.RECEITA,
                "Salário Concorrente",
                new BigDecimal("5000.00"),
                conta.getId(),
                categoria.getId(),
                null,
                null,
                LocalDate.of(2026, 1, 20),
                LocalDate.of(2026, 1, 20),
                20,
                false,
                null
        ));

        clock.setDate(LocalDate.of(2026, 4, 15));

        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<Integer>> futuros = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futuros.add(pool.submit(() -> {
                startGate.await();
                return geradorService.renovarJanelaDaRegra(criada.id());
            }));
        }

        startGate.countDown();

        int somaGerados = 0;
        for (Future<Integer> futuro : futuros) {
            somaGerados += futuro.get();
        }
        pool.shutdown();

        assertEquals(3, somaGerados);
        List<Lancamento> todosNoBanco = lancamentoRepository.findAll().stream()
                .filter(l -> criada.id().equals(l.getRecorrenciaId()))
                .toList();
        assertEquals(15, todosNoBanco.size());
        assertTrue(todosNoBanco.stream().allMatch(l -> l.getTipo() == TipoLancamento.RECEITA));
    }

    @Test
    void deveContinuarProcessandoDemaisRegrasQuandoUmaFalharNoPostgres() {
        RecorrenciaResponseDTO regra1 = recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.DESPESA, "Despesa 1", new BigDecimal("100.00"), conta.getId(), categoria.getId(), null, null,
                LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 10), 10, false, null));
        RecorrenciaResponseDTO regra2 = recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.RECEITA, "Receita 2", new BigDecimal("200.00"), conta.getId(), categoria.getId(), null, null,
                LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 10), 10, false, null));

        clock.setDate(LocalDate.of(2026, 2, 1));
        doThrow(new RuntimeException("Erro simulado em regra 1"))
                .when(geradorService).renovarJanelaDaRegra(regra1.id());

        int totalGerado = recorrenciaService.renovarJanelasAtivas();
        assertEquals(1, totalGerado);

        assertTrue(lancamentoRepository.findCompetenciasByRecorrenciaId(regra2.id()).contains("2027-01"));
        assertFalse(lancamentoRepository.findCompetenciasByRecorrenciaId(regra1.id()).contains("2027-01"));
    }

    static final class MutableClock extends Clock {
        private volatile Instant instant;

        MutableClock(LocalDate dataInicial) {
            setDate(dataInicial);
        }

        void setDate(LocalDate data) {
            this.instant = data.atStartOfDay(ZONA).toInstant();
        }

        @Override
        public ZoneId getZone() {
            return ZONA;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
