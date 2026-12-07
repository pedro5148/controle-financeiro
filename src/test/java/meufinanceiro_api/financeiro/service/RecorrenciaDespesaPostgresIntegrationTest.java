package meufinanceiro_api.financeiro.service;

import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.domain.RecorrenciaDespesa;
import meufinanceiro_api.financeiro.dto.EncerrarRecorrenciaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaResponseDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaUpdateDTO;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.repository.CategoriaRepository;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaDespesaExcecaoRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaDespesaRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaDespesaVigenciaRepository;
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
@Import(RecorrenciaDespesaPostgresIntegrationTest.ClockTestConfig.class)
@TestPropertySource(properties = {
        "app.recorrencias.executar-ao-iniciar=false",
        "spring.task.scheduling.enabled=false"
})
class RecorrenciaDespesaPostgresIntegrationTest {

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
    private RecorrenciaDespesaService recorrenciaService;

    @MockitoSpyBean
    private RecorrenciaDespesaGeradorService geradorService;

    @Autowired
    private LancamentoService lancamentoService;

    @Autowired
    private ContaRepository contaRepository;

    @Autowired
    private CategoriaRepository categoriaRepository;

    @Autowired
    private LancamentoRepository lancamentoRepository;

    @Autowired
    private RecorrenciaDespesaRepository recorrenciaRepository;

    @Autowired
    private RecorrenciaDespesaVigenciaRepository vigenciaRepository;

    @Autowired
    private RecorrenciaDespesaExcecaoRepository excecaoRepository;

    private Conta conta;
    private Categoria categoria;

    @BeforeEach
    void setUp() {
        reset(geradorService);
        clock.setDate(LocalDate.of(2026, 1, 10));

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
        categoria.setNome("Moradia Integração");
        categoria.setAtivo(true);
        categoria = categoriaRepository.saveAndFlush(categoria);
    }

    @Test
    void deveAplicarReajusteFuturoAlemDaJanelaSemAnteciparValoresNoPostgres() {
        RecorrenciaDespesaResponseDTO criada = recorrenciaService.criar(new RecorrenciaDespesaRequestDTO(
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
                new RecorrenciaDespesaUpdateDTO(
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
    void deveRespeitarEncerramentoFuturoAlemDaJanelaPreservandoEfetivadosEExcluidosNoPostgres() {
        RecorrenciaDespesaResponseDTO criada = recorrenciaService.criar(new RecorrenciaDespesaRequestDTO(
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

        // Exclui ocorrência de 2026-05 individualmente (registra exceção com ON CONFLICT DO NOTHING)
        Lancamento maio = lancamentoRepository.findAll().stream()
                .filter(l -> "2026-05".equals(l.getCompetenciaMensal()))
                .findFirst()
                .orElseThrow();
        lancamentoService.excluir(maio.getId(), false, false);

        // Chamar novamente o registro de exceção para a mesma competência não pode falhar nem envenenar a transação
        assertDoesNotThrow(() -> recorrenciaService.registrarExcecaoCompetencia(criada.id(), "2026-05"));

        // Encerramento futuro em 2027-03 (limite exclusivo)
        RecorrenciaDespesaResponseDTO encerramento = recorrenciaService.encerrar(
                criada.id(),
                new EncerrarRecorrenciaRequestDTO("2027-03", true)
        );
        assertTrue(encerramento.ativo());

        clock.setDate(LocalDate.of(2026, 6, 1));
        int gerados = recorrenciaService.renovarJanelasAtivas();
        assertEquals(2, gerados); // Apenas 2027-01 e 2027-02

        RecorrenciaDespesa regraFinal = recorrenciaRepository.findById(criada.id()).orElseThrow();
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
        RecorrenciaDespesaResponseDTO criada = recorrenciaService.criar(new RecorrenciaDespesaRequestDTO(
                "Seguro Auto",
                new BigDecimal("300.00"),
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

        // Avança 3 meses: exatamente 3 competências faltantes (2027-01, 2027-02, 2027-03)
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
        long totalNoBanco = lancamentoRepository.findAll().stream()
                .filter(l -> criada.id().equals(l.getRecorrenciaId()))
                .count();
        assertEquals(15, totalNoBanco);
    }

    @Test
    void deveContinuarProcessandoDemaisRegrasQuandoUmaFalharNoPostgres() {
        RecorrenciaDespesaResponseDTO regra1 = recorrenciaService.criar(new RecorrenciaDespesaRequestDTO(
                "Despesa 1", new BigDecimal("100.00"), conta.getId(), categoria.getId(), null, null,
                LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 10), 10, false, null));
        RecorrenciaDespesaResponseDTO regra2 = recorrenciaService.criar(new RecorrenciaDespesaRequestDTO(
                "Despesa 2", new BigDecimal("200.00"), conta.getId(), categoria.getId(), null, null,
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
