package meufinanceiro_api.financeiro.service;

import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.domain.RecebimentoReceitaAuditoria;
import meufinanceiro_api.financeiro.dto.*;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoEventoAuditoriaRecebimento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.enums.TipoRecorrencia;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.repository.CategoriaRepository;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.RecebimentoReceitaAuditoriaRepository;
import meufinanceiro_api.financeiro.repository.RecebimentoReceitaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

@SpringBootTest
@Testcontainers
@TestPropertySource(properties = {
        "app.recorrencias.executar-ao-iniciar=false",
        "spring.task.scheduling.enabled=false"
})
class RecebimentoReceitaPostgresIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private RecebimentoReceitaService recebimentoService;

    @Autowired
    private LancamentoService lancamentoService;

    @Autowired
    private ContaService contaService;

    @Autowired
    private RelatorioService relatorioService;

    @Autowired
    private ContaRepository contaRepository;

    @Autowired
    private CategoriaRepository categoriaRepository;

    @Autowired
    private LancamentoRepository lancamentoRepository;

    @Autowired
    private RecebimentoReceitaRepository recebimentoRepository;

    @MockitoSpyBean
    private RecebimentoReceitaAuditoriaRepository auditoriaRepository;

    private Conta contaPrincipal;
    private Conta contaSecundaria;
    private Categoria categoriaReceita;

    @BeforeEach
    void setUp() {
        reset(auditoriaRepository);
        auditoriaRepository.deleteAll();
        recebimentoRepository.deleteAll();
        lancamentoRepository.deleteAll();
        categoriaRepository.deleteAll();
        contaRepository.deleteAll();

        contaPrincipal = new Conta();
        contaPrincipal.setNome("Conta Principal");
        contaPrincipal.setSaldoInicial(BigDecimal.ZERO);
        contaPrincipal.setSaldoAtual(BigDecimal.ZERO);
        contaPrincipal.setAtivo(true);
        contaPrincipal.setPadrao(true);
        contaPrincipal = contaRepository.save(contaPrincipal);

        contaSecundaria = new Conta();
        contaSecundaria.setNome("Conta Secundária");
        contaSecundaria.setSaldoInicial(BigDecimal.ZERO);
        contaSecundaria.setSaldoAtual(BigDecimal.ZERO);
        contaSecundaria.setAtivo(true);
        contaSecundaria.setPadrao(false);
        contaSecundaria = contaRepository.save(contaSecundaria);

        categoriaReceita = new Categoria();
        categoriaReceita.setNome("Consultoria");
        categoriaReceita.setAtivo(true);
        categoriaReceita = categoriaRepository.save(categoriaReceita);
    }

    @Test
    void cenarioAceiteRecebimentoParcialEQuitacaoComSaldosFiltrosERelatorios() {
        Lancamento receita = criarReceitaPendente(new BigDecimal("1000.00"), LocalDate.of(2026, 2, 15));

        RecebimentoReceitaOperacaoResponseDTO parcial = recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(
                        new BigDecimal("400.00"),
                        contaPrincipal.getId(),
                        LocalDate.of(2026, 2, 10),
                        "Primeira parcela",
                        null
                )
        );

        assertEquals(0, new BigDecimal("1000.00").compareTo(parcial.valorPrevisto()));
        assertEquals(0, new BigDecimal("400.00").compareTo(parcial.totalRecebido()));
        assertEquals(0, new BigDecimal("600.00").compareTo(parcial.saldoRestante()));
        assertEquals(0, BigDecimal.ZERO.compareTo(parcial.valorExcedente()));
        assertEquals(StatusLancamento.PENDENTE, parcial.status());
        assertNull(parcial.dataEfetivacao());

        Conta contaAposParcial = contaRepository.findById(contaPrincipal.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("400.00").compareTo(contaAposParcial.getSaldoAtual()));

        ResumoMensalResponseDTO resumoParcial = lancamentoService.obterResumoMensal(2, 2026, null);
        assertEquals(1L, resumoParcial.receitas().quantidade());
        assertEquals(0, new BigDecimal("600.00").compareTo(resumoParcial.receitas().valorTotal()));

        SaldoMensalResponseDTO saldosParcial = contaService.obterSaldosMensais(2, 2026, null);
        assertEquals(0, BigDecimal.ZERO.compareTo(saldosParcial.saldoInicialMes()));
        assertEquals(0, new BigDecimal("400.00").compareTo(saldosParcial.saldoRealizadoPeriodo()));
        assertEquals(0, new BigDecimal("1000.00").compareTo(saldosParcial.saldoPrevistoFimMes()));

        RelatorioPorCategoriaResponseDTO relPendente = relatorioService.gerarRelatorioPorCategoria(
                2, 2026, TipoLancamento.RECEITA, StatusLancamento.PENDENTE, null, null);
        assertEquals(0, new BigDecimal("600.00").compareTo(relPendente.valorTotalPeriodo()));
        assertEquals(1L, relPendente.quantidadeTotalLancamentos());

        RelatorioPorCategoriaResponseDTO relEfetivado = relatorioService.gerarRelatorioPorCategoria(
                2, 2026, TipoLancamento.RECEITA, StatusLancamento.EFETIVADO, null, null);
        assertEquals(0, new BigDecimal("400.00").compareTo(relEfetivado.valorTotalPeriodo()));
        assertEquals(1L, relEfetivado.quantidadeTotalLancamentos());

        RelatorioPorCategoriaResponseDTO relTodos = relatorioService.gerarRelatorioPorCategoria(
                2, 2026, TipoLancamento.RECEITA, null, null, null);
        assertEquals(0, new BigDecimal("1000.00").compareTo(relTodos.valorTotalPeriodo()));
        assertEquals(1L, relTodos.quantidadeTotalLancamentos());

        RecebimentoReceitaOperacaoResponseDTO quitacao = recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(
                        new BigDecimal("600.00"),
                        contaSecundaria.getId(),
                        LocalDate.of(2026, 2, 20),
                        "Quitação final",
                        false
                )
        );

        assertEquals(0, new BigDecimal("1000.00").compareTo(quitacao.valorPrevisto()));
        assertEquals(0, new BigDecimal("1000.00").compareTo(quitacao.totalRecebido()));
        assertEquals(0, BigDecimal.ZERO.compareTo(quitacao.saldoRestante()));
        assertEquals(StatusLancamento.EFETIVADO, quitacao.status());
        assertEquals(LocalDate.of(2026, 2, 20), quitacao.dataEfetivacao());

        Conta c1 = contaRepository.findById(contaPrincipal.getId()).orElseThrow();
        Conta c2 = contaRepository.findById(contaSecundaria.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("400.00").compareTo(c1.getSaldoAtual()));
        assertEquals(0, new BigDecimal("600.00").compareTo(c2.getSaldoAtual()));

        ContaResponseDTO c2Atualizada = contaService.atualizar(
                c2.getId(), new ContaRequestDTO("Conta Secundária", BigDecimal.ZERO, false, true));
        assertEquals(0, new BigDecimal("600.00").compareTo(c2Atualizada.saldoAtual()));

        Page<LancamentoResponseDTO> filtroContaSecundaria = lancamentoService.listar(
                null, TipoLancamento.RECEITA, StatusLancamento.EFETIVADO, contaSecundaria.getId(),
                null, null, null, null, null, null, 2, 2026, PageRequest.of(0, 20));
        assertEquals(1, filtroContaSecundaria.getTotalElements());
        assertEquals(0, new BigDecimal("1000.00").compareTo(filtroContaSecundaria.getContent().get(0).valorRecebido()));
        assertEquals(0, BigDecimal.ZERO.compareTo(filtroContaSecundaria.getContent().get(0).saldoRestante()));

        ResumoMensalResponseDTO resumoQuitado = lancamentoService.obterResumoMensal(2, 2026, null);
        assertEquals(0L, resumoQuitado.receitas().quantidade());
        assertEquals(0, BigDecimal.ZERO.compareTo(resumoQuitado.receitas().valorTotal()));

        List<RecebimentoReceitaResponseDTO> historico = recebimentoService.listarRecebimentos(receita.getId());
        assertEquals(2, historico.size());

        RelatorioPorCategoriaResponseDTO relContaSec = relatorioService.gerarRelatorioPorCategoria(
                2, 2026, TipoLancamento.RECEITA, StatusLancamento.EFETIVADO, contaSecundaria.getId(), null);
        assertEquals(0, new BigDecimal("600.00").compareTo(relContaSec.valorTotalPeriodo()));
    }

    @Test
    void devePermitirRecebimentoComExcedenteAutorizadoAtualizarRelatoriosSaldosEEstornarComAuditoria() {
        Lancamento receita = criarReceitaPendente(new BigDecimal("1000.00"), LocalDate.of(2026, 12, 15));

        // Recebe R$ 300,00 -> restam R$ 700,00
        recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(new BigDecimal("300.00"), contaPrincipal.getId(), LocalDate.of(2026, 12, 1), "Parte 1", false)
        );

        // Sem autorização, R$ 720,00 é rejeitado informando saldo (700.00) e excedente (20.00)
        RegraNegocioException ex = assertThrows(RegraNegocioException.class, () -> recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(new BigDecimal("720.00"), contaSecundaria.getId(), LocalDate.of(2026, 12, 7), null, null)
        ));
        assertTrue(ex.getMessage().contains("700.00"));
        assertTrue(ex.getMessage().contains("20.00"));

        // Com ajustarValorPrevisto=true: credita 720, total sobe para 1020, efetiva e registra histórico/auditoria
        RecebimentoReceitaOperacaoResponseDTO comExcedente = recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(
                        new BigDecimal("720.00"), contaSecundaria.getId(), LocalDate.of(2026, 12, 7), "Recebimento com acréscimo", true)
        );

        assertEquals(0, new BigDecimal("1000.00").compareTo(comExcedente.valorPrevistoAnterior()));
        assertEquals(0, new BigDecimal("1020.00").compareTo(comExcedente.valorPrevisto()));
        assertEquals(0, new BigDecimal("20.00").compareTo(comExcedente.valorExcedente()));
        assertEquals(0, new BigDecimal("1020.00").compareTo(comExcedente.totalRecebido()));
        assertEquals(0, BigDecimal.ZERO.compareTo(comExcedente.saldoRestante()));
        assertEquals(StatusLancamento.EFETIVADO, comExcedente.status());
        assertEquals(LocalDate.of(2026, 12, 7), comExcedente.dataEfetivacao());

        assertEquals(0, new BigDecimal("300.00").compareTo(contaRepository.findById(contaPrincipal.getId()).orElseThrow().getSaldoAtual()));
        assertEquals(0, new BigDecimal("720.00").compareTo(contaRepository.findById(contaSecundaria.getId()).orElseThrow().getSaldoAtual()));

        // Histórico vinculado ao recebimento guarda total anterior, posterior e excedente
        List<RecebimentoReceitaResponseDTO> historico = recebimentoService.listarRecebimentos(receita.getId());
        RecebimentoReceitaResponseDTO ultimo = historico.get(0);
        assertEquals(0, new BigDecimal("1000.00").compareTo(ultimo.valorPrevistoAnterior()));
        assertEquals(0, new BigDecimal("1020.00").compareTo(ultimo.valorPrevistoPosterior()));
        assertEquals(0, new BigDecimal("20.00").compareTo(ultimo.valorExcedente()));

        // Recálculo de saldo real, resumo mensal e relatórios contabilizam R$ 1.020,00 sem duplicação
        ContaResponseDTO c2Recalc = contaService.atualizar(
                contaSecundaria.getId(), new ContaRequestDTO("Conta Secundária", BigDecimal.ZERO, false, true));
        assertEquals(0, new BigDecimal("720.00").compareTo(c2Recalc.saldoAtual()));

        ResumoMensalResponseDTO resumo = lancamentoService.obterResumoMensal(12, 2026, null);
        assertEquals(0L, resumo.receitas().quantidade());
        assertEquals(0, BigDecimal.ZERO.compareTo(resumo.receitas().valorTotal()));

        RelatorioPorCategoriaResponseDTO relEfetivado = relatorioService.gerarRelatorioPorCategoria(
                12, 2026, TipoLancamento.RECEITA, StatusLancamento.EFETIVADO, null, null);
        assertEquals(0, new BigDecimal("1020.00").compareTo(relEfetivado.valorTotalPeriodo()));
        assertEquals(1L, relEfetivado.quantidadeTotalLancamentos());

        RelatorioPorCategoriaResponseDTO relTodos = relatorioService.gerarRelatorioPorCategoria(
                12, 2026, TipoLancamento.RECEITA, null, null, null);
        assertEquals(0, new BigDecimal("1020.00").compareTo(relTodos.valorTotalPeriodo()));
        assertEquals(1L, relTodos.quantidadeTotalLancamentos());

        // Estorno de R$ 720,00 desfaz o acréscimo de R$ 20,00 e restaura a receita para 1000 / 300 / 700 / PENDENTE
        LancamentoResponseDTO estornado = recebimentoService.estornarRecebimento(receita.getId(), comExcedente.recebimento().id());
        assertEquals(0, new BigDecimal("1000.00").compareTo(estornado.valor()));
        assertEquals(0, new BigDecimal("300.00").compareTo(estornado.valorRecebido()));
        assertEquals(0, new BigDecimal("700.00").compareTo(estornado.saldoRestante()));
        assertEquals(StatusLancamento.PENDENTE, estornado.status());
        assertNull(estornado.dataEfetivacao());
        assertEquals(0, BigDecimal.ZERO.compareTo(contaRepository.findById(contaSecundaria.getId()).orElseThrow().getSaldoAtual()));

        // Auditoria preservada com evento de ajuste e evento de estorno
        List<RecebimentoReceitaAuditoria> auditorias = auditoriaRepository.findAllByLancamentoIdOrderByIdAsc(receita.getId());
        assertEquals(2, auditorias.size());
        assertEquals(TipoEventoAuditoriaRecebimento.AJUSTE_EXCEDENTE, auditorias.get(0).getTipoEvento());
        assertEquals(TipoEventoAuditoriaRecebimento.ESTORNO_AJUSTE_EXCEDENTE, auditorias.get(1).getTipoEvento());
        assertEquals(0, new BigDecimal("1020.00").compareTo(auditorias.get(1).getValorPrevistoAnterior()));
        assertEquals(0, new BigDecimal("1000.00").compareTo(auditorias.get(1).getValorPrevistoPosterior()));
    }

    @Test
    void devePreservarAjustePosteriorIndependenteAoEstornarRecebimentoComExcedente() {
        Lancamento receita = criarReceitaPendente(new BigDecimal("1000.00"), LocalDate.of(2026, 12, 15));

        recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(new BigDecimal("300.00"), contaPrincipal.getId(), LocalDate.of(2026, 12, 1), null, false)
        );
        RecebimentoReceitaOperacaoResponseDTO comExcedente = recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(new BigDecimal("720.00"), contaSecundaria.getId(), LocalDate.of(2026, 12, 7), null, true)
        );

        // Ajuste manual independente posterior (+R$ 80,00 -> total passa para R$ 1.100,00)
        lancamentoService.atualizarValor(receita.getId(), new AtualizarValorLancamentoRequestDTO(new BigDecimal("1100.00")));

        // Estorno de R$ 720,00 desfaz apenas o excedente de R$ 20,00 -> total fica R$ 1.080,00 (preservando os +R$ 80,00)
        LancamentoResponseDTO aposEstorno = recebimentoService.estornarRecebimento(receita.getId(), comExcedente.recebimento().id());
        assertEquals(0, new BigDecimal("1080.00").compareTo(aposEstorno.valor()));
        assertEquals(0, new BigDecimal("300.00").compareTo(aposEstorno.valorRecebido()));
        assertEquals(0, new BigDecimal("780.00").compareTo(aposEstorno.saldoRestante()));
        assertEquals(StatusLancamento.PENDENTE, aposEstorno.status());
    }

    @Test
    void deveGarantirRollbackCompletoQuandoFalhaOcorrerNaTransacaoDeExcedente() {
        Lancamento receita = criarReceitaPendente(new BigDecimal("1000.00"), LocalDate.of(2026, 12, 15));
        recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(new BigDecimal("300.00"), contaPrincipal.getId(), LocalDate.of(2026, 12, 1), null, false)
        );

        doThrow(new RuntimeException("Falha simulada na auditoria"))
                .when(auditoriaRepository).save(any(RecebimentoReceitaAuditoria.class));

        assertThrows(RuntimeException.class, () -> recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(new BigDecimal("720.00"), contaSecundaria.getId(), LocalDate.of(2026, 12, 7), null, true)
        ));

        Lancamento inalterada = lancamentoRepository.findById(receita.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("1000.00").compareTo(inalterada.getValor()));
        assertEquals(0, new BigDecimal("300.00").compareTo(inalterada.getValorRecebido()));
        assertEquals(StatusLancamento.PENDENTE, inalterada.getStatus());
        assertEquals(0, BigDecimal.ZERO.compareTo(contaRepository.findById(contaSecundaria.getId()).orElseThrow().getSaldoAtual()));
        assertEquals(1, recebimentoRepository.findAllByLancamentoIdOrderByDataRecebimentoDescIdDesc(receita.getId()).size());
    }

    @Test
    void naoDevePropagarAcrescimoDeExcedenteParaOutrasParcelasDoGrupo() {
        Lancamento parcela1 = criarReceitaPendente(new BigDecimal("1000.00"), LocalDate.of(2026, 5, 10));
        parcela1.setTipoRecorrencia(TipoRecorrencia.PARCELADO);
        parcela1.setParcelaAtual(1);
        parcela1.setTotalParcelas(2);
        parcela1.setGrupoParcelamentoId(parcela1.getId());
        parcela1 = lancamentoRepository.save(parcela1);

        Lancamento parcela2 = criarReceitaPendente(new BigDecimal("1000.00"), LocalDate.of(2026, 6, 10));
        parcela2.setTipoRecorrencia(TipoRecorrencia.PARCELADO);
        parcela2.setParcelaAtual(2);
        parcela2.setTotalParcelas(2);
        parcela2.setGrupoParcelamentoId(parcela1.getId());
        parcela2 = lancamentoRepository.save(parcela2);

        recebimentoService.registrarRecebimento(
                parcela1.getId(),
                new RecebimentoReceitaRequestDTO(new BigDecimal("1050.00"), contaPrincipal.getId(), LocalDate.of(2026, 5, 10), "Bônus", true)
        );

        Lancamento p1 = lancamentoRepository.findById(parcela1.getId()).orElseThrow();
        Lancamento p2 = lancamentoRepository.findById(parcela2.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("1050.00").compareTo(p1.getValor()));
        assertEquals(StatusLancamento.EFETIVADO, p1.getStatus());
        assertEquals(0, new BigDecimal("1000.00").compareTo(p2.getValor()));
        assertEquals(StatusLancamento.PENDENTE, p2.getStatus());
    }

    @Test
    void devePermitirRecebimentosSucessivosEEstornoComReabertura() {
        Lancamento receita = criarReceitaPendente(new BigDecimal("900.00"), LocalDate.of(2026, 2, 15));

        RecebimentoReceitaOperacaoResponseDTO r1 = recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(new BigDecimal("200.00"), contaPrincipal.getId(), LocalDate.of(2026, 2, 5), "Parte 1", false));
        RecebimentoReceitaOperacaoResponseDTO r2 = recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(new BigDecimal("300.00"), contaSecundaria.getId(), LocalDate.of(2026, 2, 10), "Parte 2", false));
        RecebimentoReceitaOperacaoResponseDTO r3 = recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(new BigDecimal("400.00"), contaPrincipal.getId(), LocalDate.of(2026, 2, 15), "Parte 3", false));

        assertEquals(StatusLancamento.EFETIVADO, r3.status());
        assertEquals(0, new BigDecimal("600.00").compareTo(contaRepository.findById(contaPrincipal.getId()).orElseThrow().getSaldoAtual()));
        assertEquals(0, new BigDecimal("300.00").compareTo(contaRepository.findById(contaSecundaria.getId()).orElseThrow().getSaldoAtual()));

        LancamentoResponseDTO aposEstorno = recebimentoService.estornarRecebimento(receita.getId(), r2.recebimento().id());

        assertEquals(StatusLancamento.PENDENTE, aposEstorno.status());
        assertNull(aposEstorno.dataEfetivacao());
        assertEquals(0, new BigDecimal("600.00").compareTo(aposEstorno.valorRecebido()));
        assertEquals(0, new BigDecimal("300.00").compareTo(aposEstorno.saldoRestante()));
        assertEquals(0, new BigDecimal("600.00").compareTo(contaRepository.findById(contaPrincipal.getId()).orElseThrow().getSaldoAtual()));
        assertEquals(0, BigDecimal.ZERO.compareTo(contaRepository.findById(contaSecundaria.getId()).orElseThrow().getSaldoAtual()));

        RecebimentoReceitaOperacaoResponseDTO novaQuitacao = recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(new BigDecimal("300.00"), contaPrincipal.getId(), LocalDate.of(2026, 2, 18), "Nova quitação", false));
        assertEquals(StatusLancamento.EFETIVADO, novaQuitacao.status());
        assertEquals(0, new BigDecimal("900.00").compareTo(contaRepository.findById(contaPrincipal.getId()).orElseThrow().getSaldoAtual()));
        assertEquals(3, recebimentoService.listarRecebimentos(receita.getId()).size());
        assertNotNull(r1.recebimento().id());
    }

    @Test
    void deveGarantirProtecaoContraRecebimentosSimultaneosQueUltrapassemOSaldo() throws Exception {
        Lancamento receita = criarReceitaPendente(new BigDecimal("1000.00"), LocalDate.of(2026, 2, 15));

        int totalThreads = 5;
        BigDecimal valorPorThread = new BigDecimal("300.00");

        ExecutorService executor = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch prontos = new CountDownLatch(totalThreads);
        CountDownLatch iniciar = new CountDownLatch(1);

        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < totalThreads; i++) {
            final int idx = i;
            futures.add(executor.submit(() -> {
                prontos.countDown();
                iniciar.await();
                try {
                    recebimentoService.registrarRecebimento(
                            receita.getId(),
                            new RecebimentoReceitaRequestDTO(
                                    valorPorThread,
                                    contaPrincipal.getId(),
                                    LocalDate.of(2026, 2, 10),
                                    "Concorrente " + idx,
                                    false
                            )
                    );
                    return true;
                } catch (RegraNegocioException ex) {
                    return false;
                }
            }));
        }

        assertTrue(prontos.await(10, TimeUnit.SECONDS));
        iniciar.countDown();

        int sucessos = 0;
        int rejeitados = 0;
        for (Future<Boolean> future : futures) {
            if (future.get(15, TimeUnit.SECONDS)) {
                sucessos++;
            } else {
                rejeitados++;
            }
        }
        executor.shutdownNow();

        assertEquals(3, sucessos);
        assertEquals(2, rejeitados);

        Lancamento atualizado = lancamentoRepository.findById(receita.getId()).orElseThrow();
        Conta contaAtualizada = contaRepository.findById(contaPrincipal.getId()).orElseThrow();

        assertEquals(0, new BigDecimal("900.00").compareTo(atualizado.getValorRecebido()));
        assertEquals(0, new BigDecimal("100.00").compareTo(atualizado.getSaldoRestante()));
        assertEquals(StatusLancamento.PENDENTE, atualizado.getStatus());
        assertEquals(0, new BigDecimal("900.00").compareTo(contaAtualizada.getSaldoAtual()));
        assertEquals(3, recebimentoRepository.findAllByLancamentoIdOrderByDataRecebimentoDescIdDesc(receita.getId()).size());
    }

    @Test
    void deveGarantirProtecaoEmRecebimentosSimultaneosComExcedenteAutorizado() throws Exception {
        Lancamento receita = criarReceitaPendente(new BigDecimal("1000.00"), LocalDate.of(2026, 12, 15));
        recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(new BigDecimal("300.00"), contaPrincipal.getId(), LocalDate.of(2026, 12, 1), null, false)
        );

        int totalThreads = 3;
        ExecutorService executor = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch prontos = new CountDownLatch(totalThreads);
        CountDownLatch iniciar = new CountDownLatch(1);

        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < totalThreads; i++) {
            final int idx = i;
            futures.add(executor.submit(() -> {
                prontos.countDown();
                iniciar.await();
                try {
                    recebimentoService.registrarRecebimento(
                            receita.getId(),
                            new RecebimentoReceitaRequestDTO(
                                    new BigDecimal("720.00"),
                                    contaSecundaria.getId(),
                                    LocalDate.of(2026, 12, 7),
                                    "Concorrente excedente " + idx,
                                    true
                            )
                    );
                    return true;
                } catch (RegraNegocioException ex) {
                    return false;
                }
            }));
        }

        assertTrue(prontos.await(10, TimeUnit.SECONDS));
        iniciar.countDown();

        int sucessos = 0;
        int rejeitados = 0;
        for (Future<Boolean> future : futures) {
            if (future.get(15, TimeUnit.SECONDS)) {
                sucessos++;
            } else {
                rejeitados++;
            }
        }
        executor.shutdownNow();

        assertEquals(1, sucessos, "Apenas um recebimento com excedente deve quitar a receita");
        assertEquals(2, rejeitados, "Os demais devem ser rejeitados pois a receita já foi efetivada");

        Lancamento atualizado = lancamentoRepository.findById(receita.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("1020.00").compareTo(atualizado.getValor()));
        assertEquals(0, new BigDecimal("1020.00").compareTo(atualizado.getValorRecebido()));
        assertEquals(StatusLancamento.EFETIVADO, atualizado.getStatus());
        assertEquals(0, new BigDecimal("720.00").compareTo(contaRepository.findById(contaSecundaria.getId()).orElseThrow().getSaldoAtual()));
    }

    @Test
    void deveAplicarRegrasDeEdicaoAtualizacaoValorEfetivacaoReaberturaEExclusaoComRecebimentos() {
        Lancamento receita = criarReceitaPendente(new BigDecimal("1000.00"), LocalDate.of(2026, 2, 15));

        RecebimentoReceitaOperacaoResponseDTO r1 = recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(new BigDecimal("400.00"), contaPrincipal.getId(), LocalDate.of(2026, 2, 10), null, false));

        assertThrows(RegraNegocioException.class, () -> lancamentoService.efetivar(receita.getId(), LocalDate.of(2026, 2, 15), null));
        assertThrows(RegraNegocioException.class, () -> lancamentoService.excluir(receita.getId(), false, false));
        assertThrows(RegraNegocioException.class, () -> contaService.excluir(contaPrincipal.getId()));
        assertThrows(RegraNegocioException.class, () -> lancamentoService.atualizarValor(
                receita.getId(), new AtualizarValorLancamentoRequestDTO(new BigDecimal("350.00"))));

        LancamentoResponseDTO reduzidoParaRecebido = lancamentoService.atualizarValor(
                receita.getId(), new AtualizarValorLancamentoRequestDTO(new BigDecimal("400.00")));
        assertEquals(StatusLancamento.EFETIVADO, reduzidoParaRecebido.status());
        assertEquals(0, BigDecimal.ZERO.compareTo(reduzidoParaRecebido.saldoRestante()));
        assertEquals(0, new BigDecimal("400.00").compareTo(contaRepository.findById(contaPrincipal.getId()).orElseThrow().getSaldoAtual()));

        assertThrows(RegraNegocioException.class, () -> lancamentoService.marcarComoPendente(receita.getId()));

        LancamentoResponseDTO aumentado = lancamentoService.atualizarValor(
                receita.getId(), new AtualizarValorLancamentoRequestDTO(new BigDecimal("800.00")));
        assertEquals(StatusLancamento.PENDENTE, aumentado.status());
        assertEquals(0, new BigDecimal("400.00").compareTo(aumentado.saldoRestante()));
        assertEquals(0, new BigDecimal("400.00").compareTo(contaRepository.findById(contaPrincipal.getId()).orElseThrow().getSaldoAtual()));

        recebimentoService.estornarRecebimento(receita.getId(), r1.recebimento().id());
        lancamentoService.excluir(receita.getId(), false, false);
        assertFalse(lancamentoRepository.existsById(receita.getId()));
        assertEquals(0, BigDecimal.ZERO.compareTo(contaRepository.findById(contaPrincipal.getId()).orElseThrow().getSaldoAtual()));
    }

    @Test
    void deveValidarERecalcularStatusDeParcelasComRecebimentosNaEdicaoEmGrupo() {
        Lancamento parcela1 = criarReceitaPendente(new BigDecimal("1000.00"), LocalDate.of(2026, 3, 10));
        parcela1.setTipoRecorrencia(TipoRecorrencia.PARCELADO);
        parcela1.setParcelaAtual(1);
        parcela1.setTotalParcelas(2);
        parcela1.setGrupoParcelamentoId(parcela1.getId());
        parcela1 = lancamentoRepository.save(parcela1);

        Lancamento parcela2 = criarReceitaPendente(new BigDecimal("1000.00"), LocalDate.of(2026, 4, 10));
        parcela2.setTipoRecorrencia(TipoRecorrencia.PARCELADO);
        parcela2.setParcelaAtual(2);
        parcela2.setTotalParcelas(2);
        parcela2.setGrupoParcelamentoId(parcela1.getId());
        parcela2 = lancamentoRepository.save(parcela2);

        LocalDate dataRecebimentoParcela2 = LocalDate.of(2026, 3, 25);
        recebimentoService.registrarRecebimento(
                parcela2.getId(),
                new RecebimentoReceitaRequestDTO(new BigDecimal("400.00"), contaPrincipal.getId(), dataRecebimentoParcela2, "Adiantamento", false)
        );

        final Long parcela1Id = parcela1.getId();

        LancamentoUpdateDTO converterParaDespesa = new LancamentoUpdateDTO(
                TipoLancamento.DESPESA, "Alterado para despesa", new BigDecimal("1000.00"),
                null, null, null, contaPrincipal.getId(), null, categoriaReceita.getId(), null,
                LocalDate.of(2026, 3, 5), LocalDate.of(2026, 3, 10), null,
                StatusLancamento.PENDENTE, null, null, null
        );
        assertThrows(RegraNegocioException.class, () -> lancamentoService.atualizar(parcela1Id, converterParaDespesa, true));
        Lancamento parcela2AposErroTipo = lancamentoRepository.findById(parcela2.getId()).orElseThrow();
        assertEquals(TipoLancamento.RECEITA, parcela2AposErroTipo.getTipo());
        assertEquals(StatusLancamento.PENDENTE, parcela2AposErroTipo.getStatus());

        LancamentoUpdateDTO reduzirAbaixoDoRecebido = new LancamentoUpdateDTO(
                TipoLancamento.RECEITA, "Valor menor", new BigDecimal("300.00"),
                null, null, null, contaPrincipal.getId(), null, categoriaReceita.getId(), null,
                LocalDate.of(2026, 3, 5), LocalDate.of(2026, 3, 10), null,
                StatusLancamento.PENDENTE, null, null, null
        );
        assertThrows(RegraNegocioException.class, () -> lancamentoService.atualizar(parcela1Id, reduzirAbaixoDoRecebido, true));

        LancamentoUpdateDTO reduzirParaIgualAoRecebido = new LancamentoUpdateDTO(
                TipoLancamento.RECEITA, "Valor ajustado", new BigDecimal("400.00"),
                null, null, null, contaPrincipal.getId(), null, categoriaReceita.getId(), null,
                LocalDate.of(2026, 3, 5), LocalDate.of(2026, 3, 10), null,
                StatusLancamento.PENDENTE, null, null, null
        );
        lancamentoService.atualizar(parcela1Id, reduzirParaIgualAoRecebido, true);

        Lancamento parcela2Quitada = lancamentoRepository.findById(parcela2.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("400.00").compareTo(parcela2Quitada.getValor()));
        assertEquals(0, BigDecimal.ZERO.compareTo(parcela2Quitada.getSaldoRestante()));
        assertEquals(StatusLancamento.EFETIVADO, parcela2Quitada.getStatus());
        assertEquals(dataRecebimentoParcela2, parcela2Quitada.getDataEfetivacao());
    }

    @Test
    void deveRejeitarRecebimentoComMaisDeDuasCasasDecimaisSemArredondarParaZeroSaldo() {
        Lancamento receita = criarReceitaPendente(new BigDecimal("1.00"), LocalDate.of(2026, 3, 10));

        assertThrows(RegraNegocioException.class, () -> recebimentoService.registrarRecebimento(
                receita.getId(),
                new RecebimentoReceitaRequestDTO(new BigDecimal("0.999"), contaPrincipal.getId(), LocalDate.of(2026, 3, 10), null, true)
        ));

        Lancamento inalterada = lancamentoRepository.findById(receita.getId()).orElseThrow();
        assertEquals(StatusLancamento.PENDENTE, inalterada.getStatus());
        assertEquals(0, BigDecimal.ZERO.compareTo(inalterada.getValorRecebido()));
        assertEquals(0, new BigDecimal("1.00").compareTo(inalterada.getSaldoRestante()));
        assertEquals(0, BigDecimal.ZERO.compareTo(contaRepository.findById(contaPrincipal.getId()).orElseThrow().getSaldoAtual()));
    }

    private Lancamento criarReceitaPendente(BigDecimal valor, LocalDate vencimento) {
        Lancamento l = new Lancamento();
        l.setTipo(TipoLancamento.RECEITA);
        l.setDescricao("Receita teste");
        l.setValor(valor);
        l.setValorRecebido(BigDecimal.ZERO);
        l.setConta(contaPrincipal);
        l.setCategoria(categoriaReceita);
        l.setDataLancamento(vencimento.minusDays(5));
        l.setDataVencimento(vencimento);
        l.setStatus(StatusLancamento.PENDENTE);
        l.setTipoRecorrencia(TipoRecorrencia.NENHUMA);
        l.setParcelaAtual(1);
        l.setTotalParcelas(1);
        return lancamentoRepository.save(l);
    }
}
