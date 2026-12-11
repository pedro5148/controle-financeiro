package meufinanceiro_api.financeiro.service;

import meufinanceiro_api.faturamento.repository.FaturaRepository;
import meufinanceiro_api.faturamento.service.CartaoCreditoService;
import meufinanceiro_api.faturamento.service.FaturaService;
import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.domain.RecorrenciaDespesa;
import meufinanceiro_api.financeiro.domain.RecorrenciaDespesaExcecao;
import meufinanceiro_api.financeiro.domain.RecorrenciaDespesaVigencia;
import meufinanceiro_api.financeiro.domain.Subcategoria;
import meufinanceiro_api.financeiro.dto.CategoriaResponseDTO;
import meufinanceiro_api.financeiro.dto.ContaResponseDTO;
import meufinanceiro_api.financeiro.dto.EncerrarRecorrenciaRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoResponseDTO;
import meufinanceiro_api.financeiro.dto.LancamentoUpdateDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaResponseDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaUpdateDTO;
import meufinanceiro_api.financeiro.dto.SubcategoriaResponseDTO;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoAjusteLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.enums.TipoRecorrencia;
import meufinanceiro_api.financeiro.enums.TipoValorParcelamento;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.mapper.LancamentoMapper;
import meufinanceiro_api.financeiro.mapper.RecorrenciaDespesaMapper;
import meufinanceiro_api.financeiro.repository.CategoriaRepository;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaDespesaExcecaoRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaDespesaRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaDespesaVigenciaRepository;
import meufinanceiro_api.financeiro.repository.SubcategoriaRepository;
import meufinanceiro_api.financeiro.service.strategy.LancamentoCreditoStrategy;
import meufinanceiro_api.financeiro.service.strategy.LancamentoNormalStrategy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class RecorrenciaDespesaServiceTest {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");

    private final RecorrenciaDespesaRepository recorrenciaRepository = mock(RecorrenciaDespesaRepository.class);
    private final RecorrenciaDespesaVigenciaRepository vigenciaRepository = mock(RecorrenciaDespesaVigenciaRepository.class);
    private final RecorrenciaDespesaExcecaoRepository excecaoRepository = mock(RecorrenciaDespesaExcecaoRepository.class);
    private final LancamentoRepository lancamentoRepository = mock(LancamentoRepository.class);
    private final ContaRepository contaRepository = mock(ContaRepository.class);
    private final CategoriaRepository categoriaRepository = mock(CategoriaRepository.class);
    private final SubcategoriaRepository subcategoriaRepository = mock(SubcategoriaRepository.class);
    private final FaturaRepository faturaRepository = mock(FaturaRepository.class);
    private final LancamentoMapper lancamentoMapper = mock(LancamentoMapper.class);
    private final RecorrenciaDespesaMapper recorrenciaMapper = mock(RecorrenciaDespesaMapper.class);

    private final MutableClock clock = new MutableClock(LocalDate.of(2026, 1, 10));

    private RecorrenciaDespesaGeradorService geradorService;
    private RecorrenciaDespesaService recorrenciaService;
    private LancamentoNormalStrategy normalStrategy;
    private LancamentoCreditoStrategy creditoStrategy;
    private LancamentoService lancamentoService;

    private final Map<Long, RecorrenciaDespesa> regrasEmMemoria = new LinkedHashMap<>();
    private final Map<Long, RecorrenciaDespesaVigencia> vigenciasEmMemoria = new LinkedHashMap<>();
    private final Map<Long, Lancamento> lancamentosEmMemoria = new LinkedHashMap<>();
    private final List<RecorrenciaDespesaExcecao> excecoesEmMemoria = new ArrayList<>();
    private final AtomicLong seqRegra = new AtomicLong(1L);
    private final AtomicLong seqVigencia = new AtomicLong(500L);
    private final AtomicLong seqLancamento = new AtomicLong(100L);
    private final AtomicLong seqExcecao = new AtomicLong(1000L);

    private Conta contaPadrao;
    private Conta contaSecundaria;
    private Categoria categoriaMoradia;
    private Subcategoria subcategoriaAluguel;

    @BeforeEach
    void setUp() {
        regrasEmMemoria.clear();
        vigenciasEmMemoria.clear();
        lancamentosEmMemoria.clear();
        excecoesEmMemoria.clear();
        seqRegra.set(1L);
        seqVigencia.set(500L);
        seqLancamento.set(100L);
        seqExcecao.set(1000L);
        clock.setDate(LocalDate.of(2026, 1, 10));

        geradorService = new RecorrenciaDespesaGeradorService(
                recorrenciaRepository, vigenciaRepository, excecaoRepository, lancamentoRepository, clock);
        recorrenciaService = new RecorrenciaDespesaService(
                recorrenciaRepository, vigenciaRepository, excecaoRepository, lancamentoRepository,
                contaRepository, categoriaRepository, subcategoriaRepository,
                recorrenciaMapper, geradorService);
        normalStrategy = new LancamentoNormalStrategy(
                lancamentoRepository, contaRepository, categoriaRepository,
                subcategoriaRepository, lancamentoMapper, recorrenciaService);
        creditoStrategy = new LancamentoCreditoStrategy(
                lancamentoRepository, contaRepository, categoriaRepository,
                subcategoriaRepository, lancamentoMapper,
                mock(CartaoCreditoService.class), mock(FaturaService.class));
        lancamentoService = new LancamentoService(
                lancamentoRepository, contaRepository, faturaRepository,
                lancamentoMapper, List.of(normalStrategy, creditoStrategy));

        contaPadrao = new Conta();
        contaPadrao.setId(1L);
        contaPadrao.setNome("Conta Corrente");
        contaPadrao.setSaldoInicial(new BigDecimal("5000.00"));
        contaPadrao.setSaldoAtual(new BigDecimal("5000.00"));
        contaPadrao.setAtivo(true);

        contaSecundaria = new Conta();
        contaSecundaria.setId(2L);
        contaSecundaria.setNome("Conta Digital");
        contaSecundaria.setSaldoInicial(new BigDecimal("2000.00"));
        contaSecundaria.setSaldoAtual(new BigDecimal("2000.00"));
        contaSecundaria.setAtivo(true);

        categoriaMoradia = new Categoria();
        categoriaMoradia.setId(10L);
        categoriaMoradia.setNome("Moradia");
        categoriaMoradia.setAtivo(true);

        subcategoriaAluguel = new Subcategoria();
        subcategoriaAluguel.setId(20L);
        subcategoriaAluguel.setNome("Aluguel");
        subcategoriaAluguel.setCategoria(categoriaMoradia);
        subcategoriaAluguel.setAtivo(true);

        when(contaRepository.findById(1L)).thenReturn(Optional.of(contaPadrao));
        when(contaRepository.findById(2L)).thenReturn(Optional.of(contaSecundaria));
        when(categoriaRepository.findById(10L)).thenReturn(Optional.of(categoriaMoradia));
        when(subcategoriaRepository.findById(20L)).thenReturn(Optional.of(subcategoriaAluguel));

        configurarRepositoriosEmMemoria();
        configurarMappers();
    }

    @Test
    void deveGerarRegraE12MesesNaCriacaoComFuturosPendentesSemAlterarSaldo() {
        LancamentoRequestDTO dto = criarFixoMensalRequest(
                "Aluguel",
                new BigDecimal("1500.00"),
                LocalDate.of(2026, 1, 15),
                StatusLancamento.PENDENTE,
                null
        );

        List<LancamentoResponseDTO> criados = lancamentoService.criarLancamentos(dto);

        assertEquals(12, criados.size());
        assertEquals(1, regrasEmMemoria.size());
        assertEquals(1, vigenciasEmMemoria.size());
        assertEquals(new BigDecimal("5000.00"), contaPadrao.getSaldoAtual());

        RecorrenciaDespesa regra = regrasEmMemoria.values().iterator().next();
        assertEquals("Aluguel", regra.getDescricao());
        assertEquals(new BigDecimal("1500.00"), regra.getValorMensal());
        assertEquals(LocalDate.of(2026, 1, 15), regra.getPrimeiroVencimento());
        assertEquals(15, regra.getDiaVencimento());
        assertTrue(regra.isAtivo());

        assertEquals("2026-01", criados.get(0).competenciaMensal());
        assertEquals("2026-12", criados.get(11).competenciaMensal());
        for (LancamentoResponseDTO item : criados) {
            assertEquals(TipoRecorrencia.FIXO_MENSAL, item.tipoRecorrencia());
            assertEquals(regra.getId(), item.recorrenciaId());
            assertEquals(StatusLancamento.PENDENTE, item.status());
            assertNull(item.dataEfetivacao());
            assertNull(item.parcelaAtual());
            assertNull(item.totalParcelas());
            assertNull(item.grupoParcelamentoId());
        }
    }

    @Test
    void devePermitirPrimeiroLancamentoEfetivadoMantendoFuturosPendentes() {
        LancamentoRequestDTO dto = criarFixoMensalRequest(
                "Internet",
                new BigDecimal("120.00"),
                LocalDate.of(2026, 1, 10),
                StatusLancamento.EFETIVADO,
                LocalDate.of(2026, 1, 10)
        );

        List<LancamentoResponseDTO> criados = lancamentoService.criarLancamentos(dto);

        assertEquals(12, criados.size());
        assertEquals(StatusLancamento.EFETIVADO, criados.get(0).status());
        assertEquals(LocalDate.of(2026, 1, 10), criados.get(0).dataEfetivacao());
        assertEquals(new BigDecimal("4880.00"), contaPadrao.getSaldoAtual());

        for (int i = 1; i < criados.size(); i++) {
            assertEquals(StatusLancamento.PENDENTE, criados.get(i).status());
            assertNull(criados.get(i).dataEfetivacao());
        }
    }

    @Test
    void deveRenovarJanelaAutomaticamenteQuandoNovoMesEntraNaJanela() {
        recorrenciaService.criar(new RecorrenciaDespesaRequestDTO(
                "Academia",
                new BigDecimal("99.90"),
                1L,
                10L,
                20L,
                "Plano mensal",
                LocalDate.of(2026, 1, 5),
                LocalDate.of(2026, 1, 5),
                5,
                false,
                null
        ));

        assertEquals(12, lancamentosEmMemoria.size());

        clock.setDate(LocalDate.of(2026, 2, 1));
        int gerados = recorrenciaService.renovarJanelasAtivas();

        assertEquals(1, gerados);
        assertEquals(13, lancamentosEmMemoria.size());
        assertTrue(lancamentosEmMemoria.values().stream()
                .anyMatch(l -> "2027-01".equals(l.getCompetenciaMensal())
                        && l.getStatus() == StatusLancamento.PENDENTE
                        && l.getDataEfetivacao() == null));
    }

    @Test
    void deveRecuperarMesesFaltantesAposPeriodoDeIndisponibilidade() {
        recorrenciaService.criar(new RecorrenciaDespesaRequestDTO(
                "Streaming",
                new BigDecimal("55.90"),
                1L,
                10L,
                null,
                null,
                LocalDate.of(2026, 1, 12),
                LocalDate.of(2026, 1, 12),
                12,
                false,
                null
        ));

        assertEquals(12, lancamentosEmMemoria.size());

        clock.setDate(LocalDate.of(2026, 5, 20));
        int gerados = recorrenciaService.renovarJanelasAtivas();

        assertEquals(4, gerados);
        assertEquals(16, lancamentosEmMemoria.size());
        Set<String> competencias = lancamentosEmMemoria.values().stream()
                .map(Lancamento::getCompetenciaMensal)
                .collect(Collectors.toSet());
        assertTrue(competencias.containsAll(List.of("2027-01", "2027-02", "2027-03", "2027-04")));
    }

    @Test
    void deveRespeitarReajusteFuturoAlemDaJanelaSemAnteciparValores() {
        RecorrenciaDespesaResponseDTO criada = recorrenciaService.criar(new RecorrenciaDespesaRequestDTO(
                "Aluguel",
                new BigDecimal("100.00"),
                1L,
                10L,
                20L,
                "Valor original",
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2026, 1, 15),
                15,
                false,
                null
        ));

        // Reajuste futuro fora da janela inicial (2026-01..2026-12): começa apenas em 2027-03
        recorrenciaService.atualizarAPartirDeCompetencia(
                criada.id(),
                new RecorrenciaDespesaUpdateDTO(
                        "2027-03",
                        "Aluguel Reajustado",
                        new BigDecimal("150.00"),
                        1L,
                        10L,
                        20L,
                        "Reajuste 2027",
                        15
                )
        );

        // Snapshot atual ainda preserva R$ 100 até chegar 2027-03
        assertEquals(new BigDecimal("100.00"), regrasEmMemoria.get(criada.id()).getValorMensal());

        // Avança o relógio para 2026-05 -> gera 2027-01, 2027-02, 2027-03 e 2027-04
        clock.setDate(LocalDate.of(2026, 5, 10));
        int gerados = recorrenciaService.renovarJanelasAtivas();
        assertEquals(4, gerados);

        Map<String, Lancamento> porCompetencia = lancamentosEmMemoria.values().stream()
                .collect(Collectors.toMap(Lancamento::getCompetenciaMensal, l -> l));

        assertEquals(new BigDecimal("100.00"), porCompetencia.get("2027-01").getValor());
        assertEquals("Aluguel", porCompetencia.get("2027-01").getDescricao());
        assertEquals(new BigDecimal("100.00"), porCompetencia.get("2027-02").getValor());
        assertEquals("Aluguel", porCompetencia.get("2027-02").getDescricao());

        assertEquals(new BigDecimal("150.00"), porCompetencia.get("2027-03").getValor());
        assertEquals("Aluguel Reajustado", porCompetencia.get("2027-03").getDescricao());
        assertEquals(new BigDecimal("150.00"), porCompetencia.get("2027-04").getValor());
        assertEquals("Aluguel Reajustado", porCompetencia.get("2027-04").getDescricao());
    }

    @Test
    void deveRespeitarEncerramentoFuturoAlemDaJanelaGerandoMesesAnterioresAteOLimite() {
        RecorrenciaDespesaResponseDTO criada = recorrenciaService.criar(new RecorrenciaDespesaRequestDTO(
                "Academia",
                new BigDecimal("100.00"),
                1L,
                10L,
                null,
                null,
                LocalDate.of(2026, 1, 10),
                LocalDate.of(2026, 1, 10),
                10,
                false,
                null
        ));

        // Encerramento em 2027-03 (limite exclusivo): deve gerar 2027-01 e 2027-02, mas nunca 2027-03+
        RecorrenciaDespesaResponseDTO encerramentoAgendado = recorrenciaService.encerrar(
                criada.id(),
                new EncerrarRecorrenciaRequestDTO("2027-03", true)
        );

        assertTrue(encerramentoAgendado.ativo());
        assertEquals("2027-03", encerramentoAgendado.competenciaEncerramento());

        // Avança para 2026-02 -> gera 2027-01 e continua ativa para completar 2027-02
        clock.setDate(LocalDate.of(2026, 2, 1));
        assertEquals(1, recorrenciaService.renovarJanelasAtivas());
        assertTrue(regrasEmMemoria.get(criada.id()).isAtivo());

        // Avança para 2026-05 -> gera 2027-02, NÃO gera 2027-03 nem 2027-04, e inativa a regra
        clock.setDate(LocalDate.of(2026, 5, 1));
        assertEquals(1, recorrenciaService.renovarJanelasAtivas());
        assertFalse(regrasEmMemoria.get(criada.id()).isAtivo());

        Set<String> competencias = lancamentosEmMemoria.values().stream()
                .map(Lancamento::getCompetenciaMensal)
                .collect(Collectors.toSet());
        assertEquals(14, competencias.size());
        assertTrue(competencias.contains("2027-01"));
        assertTrue(competencias.contains("2027-02"));
        assertFalse(competencias.contains("2027-03"));
        assertFalse(competencias.contains("2027-04"));
    }

    @Test
    void deveContinuarProcessamentoDasDemaisRegrasQuandoUmaFalhar() {
        RecorrenciaDespesaResponseDTO regra1 = recorrenciaService.criar(new RecorrenciaDespesaRequestDTO(
                "Regra 1", new BigDecimal("100.00"), 1L, 10L, null, null,
                LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 10), 10, false, null));
        RecorrenciaDespesaResponseDTO regra2 = recorrenciaService.criar(new RecorrenciaDespesaRequestDTO(
                "Regra 2", new BigDecimal("200.00"), 1L, 10L, null, null,
                LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 10), 10, false, null));

        clock.setDate(LocalDate.of(2026, 2, 1));
        when(recorrenciaRepository.findByIdForUpdate(regra1.id()))
                .thenThrow(new RuntimeException("Falha simulada na regra 1"));

        int totalGerado = recorrenciaService.renovarJanelasAtivas();

        assertEquals(1, totalGerado);
        assertTrue(lancamentosEmMemoria.values().stream()
                .anyMatch(l -> regra2.id().equals(l.getRecorrenciaId()) && "2027-01".equals(l.getCompetenciaMensal())));
        assertFalse(lancamentosEmMemoria.values().stream()
                .anyMatch(l -> regra1.id().equals(l.getRecorrenciaId()) && "2027-01".equals(l.getCompetenciaMensal())));
    }

    @Test
    void devePreservarDiaDeVencimentoOriginalNosDias29A31AjustandoParaUltimoDiaQuandoNecessario() {
        RecorrenciaDespesaResponseDTO regraDia31 = recorrenciaService.criar(new RecorrenciaDespesaRequestDTO(
                "Condomínio",
                new BigDecimal("600.00"),
                1L,
                10L,
                20L,
                null,
                LocalDate.of(2026, 1, 31),
                LocalDate.of(2026, 1, 31),
                31,
                false,
                null
        ));

        Map<String, LocalDate> vencimentosDia31 = lancamentosEmMemoria.values().stream()
                .filter(l -> regraDia31.id().equals(l.getRecorrenciaId()))
                .collect(Collectors.toMap(Lancamento::getCompetenciaMensal, Lancamento::getDataVencimento));

        assertEquals(LocalDate.of(2026, 1, 31), vencimentosDia31.get("2026-01"));
        assertEquals(LocalDate.of(2026, 2, 28), vencimentosDia31.get("2026-02"));
        assertEquals(LocalDate.of(2026, 3, 31), vencimentosDia31.get("2026-03"));
        assertEquals(LocalDate.of(2026, 4, 30), vencimentosDia31.get("2026-04"));
        assertEquals(LocalDate.of(2026, 5, 31), vencimentosDia31.get("2026-05"));

        clock.setDate(LocalDate.of(2028, 1, 10));
        RecorrenciaDespesaResponseDTO regraDia29 = recorrenciaService.criar(new RecorrenciaDespesaRequestDTO(
                "Plano Saúde",
                new BigDecimal("450.00"),
                1L,
                10L,
                null,
                null,
                LocalDate.of(2028, 1, 29),
                LocalDate.of(2028, 1, 29),
                29,
                false,
                null
        ));

        Map<String, LocalDate> vencimentosDia29 = lancamentosEmMemoria.values().stream()
                .filter(l -> regraDia29.id().equals(l.getRecorrenciaId()))
                .collect(Collectors.toMap(Lancamento::getCompetenciaMensal, Lancamento::getDataVencimento));

        assertEquals(LocalDate.of(2028, 1, 29), vencimentosDia29.get("2028-01"));
        assertEquals(LocalDate.of(2028, 2, 29), vencimentosDia29.get("2028-02"));
        assertEquals(LocalDate.of(2028, 3, 29), vencimentosDia29.get("2028-03"));
    }

    @Test
    void deveEfetivarPagamentoDeUmMesDeFormaIndependenteDosDemais() {
        List<LancamentoResponseDTO> criados = lancamentoService.criarLancamentos(criarFixoMensalRequest(
                "Energia",
                new BigDecimal("250.00"),
                LocalDate.of(2026, 1, 15),
                StatusLancamento.PENDENTE,
                null
        ));

        LancamentoResponseDTO mesFevereiro = criados.get(1);
        LancamentoResponseDTO pago = lancamentoService.efetivar(mesFevereiro.id(), LocalDate.of(2026, 2, 14));

        assertEquals(StatusLancamento.EFETIVADO, pago.status());
        assertEquals(LocalDate.of(2026, 2, 14), pago.dataEfetivacao());
        assertEquals(new BigDecimal("4750.00"), contaPadrao.getSaldoAtual());

        long pendentesRestantes = lancamentosEmMemoria.values().stream()
                .filter(l -> l.getStatus() == StatusLancamento.PENDENTE)
                .count();
        assertEquals(11, pendentesRestantes);
    }

    @Test
    void deveEditarSomenteUmaOcorrenciaSemAlterarRegraNemDemaisMeses() {
        List<LancamentoResponseDTO> criados = lancamentoService.criarLancamentos(criarFixoMensalRequest(
                "Água",
                new BigDecimal("80.00"),
                LocalDate.of(2026, 1, 10),
                StatusLancamento.PENDENTE,
                null
        ));

        Long recorrenciaId = criados.get(0).recorrenciaId();
        LancamentoResponseDTO marco = criados.get(2);

        LancamentoUpdateDTO updateUnico = new LancamentoUpdateDTO(
                TipoLancamento.DESPESA,
                "Água (vazamento)",
                new BigDecimal("190.00"),
                null,
                null,
                null,
                1L,
                null,
                10L,
                20L,
                LocalDate.of(2026, 3, 10),
                LocalDate.of(2026, 3, 12),
                null,
                StatusLancamento.PENDENTE,
                "Ajuste pontual",
                null,
                null
        );

        LancamentoResponseDTO atualizado = lancamentoService.atualizar(marco.id(), updateUnico, false);

        assertEquals("Água (vazamento)", atualizado.descricao());
        assertEquals(new BigDecimal("190.00"), atualizado.valor());
        assertEquals(recorrenciaId, atualizado.recorrenciaId());
        assertEquals("2026-03", atualizado.competenciaMensal());

        RecorrenciaDespesa regra = regrasEmMemoria.get(recorrenciaId);
        assertEquals("Água", regra.getDescricao());
        assertEquals(new BigDecimal("80.00"), regra.getValorMensal());

        Lancamento abril = lancamentosEmMemoria.get(criados.get(3).id());
        assertEquals("Água", abril.getDescricao());
        assertEquals(new BigDecimal("80.00"), abril.getValor());
    }

    @Test
    void deveEditarAPartirDeCompetenciaAtualizandoPendentesPreservandoEfetivados() {
        List<LancamentoResponseDTO> criados = lancamentoService.criarLancamentos(criarFixoMensalRequest(
                "Aluguel",
                new BigDecimal("1500.00"),
                LocalDate.of(2026, 1, 15),
                StatusLancamento.EFETIVADO,
                LocalDate.of(2026, 1, 15)
        ));

        Long recorrenciaId = criados.get(0).recorrenciaId();
        lancamentoService.efetivar(criados.get(2).id(), LocalDate.of(2026, 3, 15));

        recorrenciaService.atualizarAPartirDeCompetencia(
                recorrenciaId,
                new RecorrenciaDespesaUpdateDTO(
                        "2026-03",
                        "Aluguel Reajustado",
                        new BigDecimal("1750.00"),
                        2L,
                        10L,
                        20L,
                        "Reajuste anual",
                        31
                )
        );

        assertEquals(new BigDecimal("1500.00"), lancamentosEmMemoria.get(criados.get(0).id()).getValor());
        assertEquals(new BigDecimal("1500.00"), lancamentosEmMemoria.get(criados.get(1).id()).getValor());
        assertEquals(new BigDecimal("1500.00"), lancamentosEmMemoria.get(criados.get(2).id()).getValor());
        assertEquals("Aluguel", lancamentosEmMemoria.get(criados.get(2).id()).getDescricao());

        Lancamento abril = lancamentosEmMemoria.get(criados.get(3).id());
        Lancamento maio = lancamentosEmMemoria.get(criados.get(4).id());
        assertEquals("Aluguel Reajustado", abril.getDescricao());
        assertEquals(new BigDecimal("1750.00"), abril.getValor());
        assertEquals(2L, abril.getConta().getId());
        assertEquals(LocalDate.of(2026, 4, 30), abril.getDataVencimento());
        assertEquals(LocalDate.of(2026, 5, 31), maio.getDataVencimento());
    }

    @Test
    void deveEncerrarRecorrenciaDentroDaJanelaCancelandoPendentesSemExcluirPagos() {
        List<LancamentoResponseDTO> criados = lancamentoService.criarLancamentos(criarFixoMensalRequest(
                "Academia",
                new BigDecimal("100.00"),
                LocalDate.of(2026, 1, 10),
                StatusLancamento.EFETIVADO,
                LocalDate.of(2026, 1, 10)
        ));

        Long recorrenciaId = criados.get(0).recorrenciaId();
        lancamentoService.efetivar(criados.get(1).id(), LocalDate.of(2026, 2, 10));
        lancamentoService.efetivar(criados.get(3).id(), LocalDate.of(2026, 3, 1));

        RecorrenciaDespesaResponseDTO encerrada = recorrenciaService.encerrar(
                recorrenciaId,
                new EncerrarRecorrenciaRequestDTO("2026-03", true)
        );

        assertFalse(encerrada.ativo());
        assertEquals("2026-03", encerrada.competenciaEncerramento());

        assertEquals(3, lancamentosEmMemoria.size());
        assertTrue(lancamentosEmMemoria.values().stream()
                .allMatch(l -> l.getStatus() == StatusLancamento.EFETIVADO));

        clock.setDate(LocalDate.of(2026, 6, 1));
        assertEquals(0, recorrenciaService.renovarJanelasAtivas());
        assertEquals(3, lancamentosEmMemoria.size());
    }

    @Test
    void naoDeveRecriarOcorrenciaExcluidaIndividualmenteNaProximaExecucaoDaRotina() {
        List<LancamentoResponseDTO> criados = lancamentoService.criarLancamentos(criarFixoMensalRequest(
                "Clube",
                new BigDecimal("150.00"),
                LocalDate.of(2026, 1, 10),
                StatusLancamento.PENDENTE,
                null
        ));

        LancamentoResponseDTO maio = criados.get(4);
        assertEquals("2026-05", maio.competenciaMensal());

        lancamentoService.excluir(maio.id(), false, false);

        assertFalse(lancamentosEmMemoria.containsKey(maio.id()));
        assertEquals(1, excecoesEmMemoria.size());
        assertEquals("2026-05", excecoesEmMemoria.get(0).getCompetenciaMensal());

        clock.setDate(LocalDate.of(2026, 2, 1));
        int gerados = recorrenciaService.renovarJanelasAtivas();

        assertEquals(1, gerados);
        assertFalse(lancamentosEmMemoria.values().stream()
                .anyMatch(l -> "2026-05".equals(l.getCompetenciaMensal())));
        assertTrue(lancamentosEmMemoria.values().stream()
                .anyMatch(l -> "2027-01".equals(l.getCompetenciaMensal())));
    }

    @Test
    void deveRestringirDespesaFixaForaDoCartaoESemParcelamento() {
        LancamentoRequestDTO noCartao = new LancamentoRequestDTO(
                TipoLancamento.DESPESA, "Netflix", new BigDecimal("50.00"),
                null, null, null, null, null, 10L, null,
                LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 10), null,
                StatusLancamento.PENDENTE, null, TipoRecorrencia.FIXO_MENSAL,
                null, null, 99L, null
        );
        RegraNegocioException exCartao = assertThrows(
                RegraNegocioException.class,
                () -> lancamentoService.criarLancamentos(noCartao));
        assertTrue(exCartao.getMessage().contains("cartão de crédito"));

        LancamentoRequestDTO receitaFixa = new LancamentoRequestDTO(
                TipoLancamento.RECEITA, "Salário", new BigDecimal("5000.00"),
                null, null, null, 1L, null, 10L, null,
                LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 5), null,
                StatusLancamento.PENDENTE, null, TipoRecorrencia.FIXO_MENSAL,
                null, null, null, null
        );
        assertThrows(RegraNegocioException.class, () -> lancamentoService.criarLancamentos(receitaFixa));

        LancamentoRequestDTO fixoComParcelas = new LancamentoRequestDTO(
                TipoLancamento.DESPESA, "Aluguel", new BigDecimal("1500.00"),
                null, null, null, 1L, null, 10L, null,
                LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 5), null,
                StatusLancamento.PENDENTE, null, TipoRecorrencia.FIXO_MENSAL,
                6, TipoValorParcelamento.VALOR_PARCELA, null, null
        );
        assertThrows(RegraNegocioException.class, () -> lancamentoService.criarLancamentos(fixoComParcelas));
    }

    @Test
    void deveManterFluxosAtuaisDeLancamentoAvulsoEParceladoFuncionando() {
        LancamentoRequestDTO avulso = new LancamentoRequestDTO(
                TipoLancamento.DESPESA, "Padaria", new BigDecimal("25.00"),
                null, null, null, 1L, null, 10L, null,
                LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 10), null,
                StatusLancamento.EFETIVADO, null, TipoRecorrencia.NENHUMA,
                null, null, null, null
        );

        List<LancamentoResponseDTO> avulsos = lancamentoService.criarLancamentos(avulso);
        assertEquals(1, avulsos.size());
        assertNull(avulsos.get(0).recorrenciaId());
        assertNull(avulsos.get(0).competenciaMensal());
        assertEquals(0, regrasEmMemoria.size());

        LancamentoRequestDTO parcelado = new LancamentoRequestDTO(
                TipoLancamento.DESPESA, "Notebook", new BigDecimal("3000.00"),
                null, null, null, 1L, null, 10L, null,
                LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 10), null,
                StatusLancamento.PENDENTE, null, TipoRecorrencia.PARCELADO,
                3, TipoValorParcelamento.VALOR_TOTAL, null, null
        );

        List<LancamentoResponseDTO> parcelas = lancamentoService.criarLancamentos(parcelado);
        assertEquals(3, parcelas.size());
        assertEquals(1, parcelas.get(0).parcelaAtual());
        assertEquals(3, parcelas.get(0).totalParcelas());
        assertNotNull(parcelas.get(0).grupoParcelamentoId());
        assertNull(parcelas.get(0).recorrenciaId());
        assertEquals(0, regrasEmMemoria.size());
    }

    private LancamentoRequestDTO criarFixoMensalRequest(
            String descricao,
            BigDecimal valorMensal,
            LocalDate primeiroVencimento,
            StatusLancamento statusInicial,
            LocalDate dataEfetivacaoInicial) {
        return new LancamentoRequestDTO(
                TipoLancamento.DESPESA,
                descricao,
                valorMensal,
                null,
                null,
                null,
                1L,
                null,
                10L,
                20L,
                primeiroVencimento,
                primeiroVencimento,
                dataEfetivacaoInicial,
                statusInicial,
                "Despesa mensal fixa",
                TipoRecorrencia.FIXO_MENSAL,
                null,
                null,
                null,
                null
        );
    }

    private void configurarRepositoriosEmMemoria() {
        when(recorrenciaRepository.save(any(RecorrenciaDespesa.class))).thenAnswer(inv -> salvarRegraEmMemoria(inv.getArgument(0)));
        when(recorrenciaRepository.saveAndFlush(any(RecorrenciaDespesa.class))).thenAnswer(inv -> salvarRegraEmMemoria(inv.getArgument(0)));

        when(recorrenciaRepository.findById(anyLong())).thenAnswer(inv ->
                Optional.ofNullable(regrasEmMemoria.get(inv.getArgument(0))));

        when(recorrenciaRepository.findByIdForUpdate(anyLong())).thenAnswer(inv ->
                Optional.ofNullable(regrasEmMemoria.get(inv.getArgument(0))));

        when(recorrenciaRepository.findIdsAtivas()).thenAnswer(inv ->
                regrasEmMemoria.values().stream()
                        .filter(RecorrenciaDespesa::isAtivo)
                        .map(RecorrenciaDespesa::getId)
                        .sorted()
                        .toList());

        when(recorrenciaRepository.findAllByOrderByAtivoDescDescricaoAscIdAsc()).thenAnswer(inv ->
                new ArrayList<>(regrasEmMemoria.values()));

        when(recorrenciaRepository.findByAtivoOrderByDescricaoAscIdAsc(anyBoolean())).thenAnswer(inv -> {
            boolean ativo = inv.getArgument(0);
            return regrasEmMemoria.values().stream()
                    .filter(r -> r.isAtivo() == ativo)
                    .toList();
        });

        when(vigenciaRepository.save(any(RecorrenciaDespesaVigencia.class))).thenAnswer(inv -> salvarVigenciaEmMemoria(inv.getArgument(0)));
        when(vigenciaRepository.saveAndFlush(any(RecorrenciaDespesaVigencia.class))).thenAnswer(inv -> salvarVigenciaEmMemoria(inv.getArgument(0)));

        when(vigenciaRepository.findByRecorrenciaIdOrderByCompetenciaInicioAsc(anyLong())).thenAnswer(inv -> {
            Long recId = inv.getArgument(0);
            return vigenciasEmMemoria.values().stream()
                    .filter(v -> recId.equals(v.getRecorrenciaId()))
                    .sorted(Comparator.comparing(RecorrenciaDespesaVigencia::getCompetenciaInicio))
                    .toList();
        });

        when(vigenciaRepository.findByRecorrenciaIdAndCompetenciaInicio(anyLong(), anyString())).thenAnswer(inv -> {
            Long recId = inv.getArgument(0);
            String comp = inv.getArgument(1);
            return vigenciasEmMemoria.values().stream()
                    .filter(v -> recId.equals(v.getRecorrenciaId()) && comp.equals(v.getCompetenciaInicio()))
                    .findFirst();
        });

        doAnswer(inv -> {
            Long recId = inv.getArgument(0);
            String comp = inv.getArgument(1);
            vigenciasEmMemoria.values().removeIf(v ->
                    recId.equals(v.getRecorrenciaId()) && v.getCompetenciaInicio().compareTo(comp) > 0);
            return null;
        }).when(vigenciaRepository).deleteByRecorrenciaIdAndCompetenciaInicioGreaterThan(anyLong(), anyString());

        when(lancamentoRepository.save(any(Lancamento.class))).thenAnswer(inv -> salvarLancamentoEmMemoria(inv.getArgument(0)));
        when(lancamentoRepository.saveAndFlush(any(Lancamento.class))).thenAnswer(inv -> salvarLancamentoEmMemoria(inv.getArgument(0)));
        when(lancamentoRepository.saveAll(anyIterable())).thenAnswer(inv -> {
            Iterable<Lancamento> itens = inv.getArgument(0);
            List<Lancamento> salvos = new ArrayList<>();
            for (Lancamento item : itens) {
                salvos.add(salvarLancamentoEmMemoria(item));
            }
            return salvos;
        });

        when(lancamentoRepository.inserirOcorrenciaFixaSeNaoExistir(
                anyString(), any(BigDecimal.class), anyLong(), anyLong(), any(),
                any(LocalDate.class), any(LocalDate.class), any(), anyLong(), anyString()))
                .thenAnswer(inv -> {
                    Long recId = inv.getArgument(8);
                    String comp = inv.getArgument(9);
                    boolean existe = lancamentosEmMemoria.values().stream()
                            .anyMatch(l -> recId.equals(l.getRecorrenciaId()) && comp.equals(l.getCompetenciaMensal()));
                    if (existe) {
                        return 0;
                    }
                    Lancamento novo = new Lancamento();
                    novo.setTipo(TipoLancamento.DESPESA);
                    novo.setDescricao(inv.getArgument(0));
                    BigDecimal val = inv.getArgument(1);
                    novo.setValor(val);
                    novo.setValorOriginal(val);
                    novo.setTipoAjuste(TipoAjusteLancamento.NENHUM);
                    novo.setValorAjuste(LancamentoAjusteCalculator.ZERO_MONETARIO);
                    Long contaId = inv.getArgument(2);
                    novo.setConta(contaId.equals(2L) ? contaSecundaria : contaPadrao);
                    novo.setCategoria(categoriaMoradia);
                    Long subId = inv.getArgument(4);
                    novo.setSubcategoria(subId != null ? subcategoriaAluguel : null);
                    novo.setDataLancamento(inv.getArgument(5));
                    novo.setDataVencimento(inv.getArgument(6));
                    novo.setDataEfetivacao(null);
                    novo.setStatus(StatusLancamento.PENDENTE);
                    novo.setObservacoes(inv.getArgument(7));
                    novo.setTipoRecorrencia(TipoRecorrencia.FIXO_MENSAL);
                    novo.setRecorrenciaId(recId);
                    novo.setCompetenciaMensal(comp);
                    salvarLancamentoEmMemoria(novo);
                    return 1;
                });

        when(lancamentoRepository.findById(anyLong())).thenAnswer(inv ->
                Optional.ofNullable(lancamentosEmMemoria.get(inv.getArgument(0))));

        when(lancamentoRepository.findCompetenciasByRecorrenciaId(anyLong())).thenAnswer(inv -> {
            Long recId = inv.getArgument(0);
            return lancamentosEmMemoria.values().stream()
                    .filter(l -> recId.equals(l.getRecorrenciaId()) && l.getCompetenciaMensal() != null)
                    .map(Lancamento::getCompetenciaMensal)
                    .collect(Collectors.toSet());
        });

        when(lancamentoRepository.findByRecorrenciaIdAndStatusAndCompetenciaMensalGreaterThanEqualOrderByCompetenciaMensalAsc(
                anyLong(), any(StatusLancamento.class), anyString())).thenAnswer(inv -> {
            Long recId = inv.getArgument(0);
            StatusLancamento status = inv.getArgument(1);
            String compInicio = inv.getArgument(2);
            return lancamentosEmMemoria.values().stream()
                    .filter(l -> recId.equals(l.getRecorrenciaId())
                            && l.getStatus() == status
                            && l.getCompetenciaMensal() != null
                            && l.getCompetenciaMensal().compareTo(compInicio) >= 0)
                    .sorted(Comparator.comparing(Lancamento::getCompetenciaMensal))
                    .toList();
        });

        doAnswer(inv -> {
            Lancamento item = inv.getArgument(0);
            lancamentosEmMemoria.remove(item.getId());
            return null;
        }).when(lancamentoRepository).delete(any(Lancamento.class));

        doAnswer(inv -> {
            Iterable<Lancamento> itens = inv.getArgument(0);
            for (Lancamento item : itens) {
                lancamentosEmMemoria.remove(item.getId());
            }
            return null;
        }).when(lancamentoRepository).deleteAll(anyIterable());

        when(excecaoRepository.findCompetenciasByRecorrenciaId(anyLong())).thenAnswer(inv -> {
            Long recId = inv.getArgument(0);
            return excecoesEmMemoria.stream()
                    .filter(e -> recId.equals(e.getRecorrenciaId()))
                    .map(RecorrenciaDespesaExcecao::getCompetenciaMensal)
                    .collect(Collectors.toSet());
        });

        when(excecaoRepository.inserirSeNaoExistir(anyLong(), anyString())).thenAnswer(inv -> {
            Long recId = inv.getArgument(0);
            String comp = inv.getArgument(1);
            boolean existe = excecoesEmMemoria.stream()
                    .anyMatch(e -> recId.equals(e.getRecorrenciaId()) && comp.equals(e.getCompetenciaMensal()));
            if (existe) {
                return 0;
            }
            RecorrenciaDespesaExcecao exc = new RecorrenciaDespesaExcecao(recId, comp);
            exc.setId(seqExcecao.getAndIncrement());
            excecoesEmMemoria.add(exc);
            return 1;
        });
    }

    private RecorrenciaDespesa salvarRegraEmMemoria(RecorrenciaDespesa regra) {
        if (regra.getId() == null) {
            regra.setId(seqRegra.getAndIncrement());
        }
        regrasEmMemoria.put(regra.getId(), regra);
        return regra;
    }

    private RecorrenciaDespesaVigencia salvarVigenciaEmMemoria(RecorrenciaDespesaVigencia vigencia) {
        if (vigencia.getId() == null) {
            vigencia.setId(seqVigencia.getAndIncrement());
        }
        vigenciasEmMemoria.put(vigencia.getId(), vigencia);
        return vigencia;
    }

    private Lancamento salvarLancamentoEmMemoria(Lancamento item) {
        if (item.getId() == null) {
            if (item.getRecorrenciaId() != null && item.getCompetenciaMensal() != null) {
                boolean duplicado = lancamentosEmMemoria.values().stream()
                        .anyMatch(l -> item.getRecorrenciaId().equals(l.getRecorrenciaId())
                                && item.getCompetenciaMensal().equals(l.getCompetenciaMensal()));
                if (duplicado) {
                    throw new DataIntegrityViolationException("uk_lancamentos_recorrencia_competencia");
                }
            }
            item.setId(seqLancamento.getAndIncrement());
        }
        lancamentosEmMemoria.put(item.getId(), item);
        return item;
    }

    private void configurarMappers() {
        when(lancamentoMapper.toEntity(any(LancamentoRequestDTO.class))).thenAnswer(inv -> {
            LancamentoRequestDTO dto = inv.getArgument(0);
            Lancamento entity = new Lancamento();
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
            entity.setTipoRecorrencia(dto.tipoRecorrencia());
            entity.setCartaoCreditoId(dto.cartaoCreditoId());
            entity.setDocumentoFiscalId(dto.documentoFiscalId());
            return entity;
        });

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
            Lancamento e = inv.getArgument(0);
            return new LancamentoResponseDTO(
                    e.getId(),
                    e.getTipo(),
                    e.getDescricao(),
                    e.getValor(),
                    e.getValorOriginal(),
                    e.getTipoAjuste(),
                    e.getValorAjuste(),
                    e.getConta() != null ? new ContaResponseDTO(e.getConta().getId(), e.getConta().getNome(), e.getConta().getSaldoInicial(), e.getConta().getSaldoAtual(), e.getConta().getDataCriacao(), e.getConta().isPadrao(), e.getConta().isAtivo()) : null,
                    null,
                    e.getCategoria() != null ? new CategoriaResponseDTO(e.getCategoria().getId(), e.getCategoria().getNome(), e.getCategoria().isAtivo(), null) : null,
                    e.getSubcategoria() != null ? new SubcategoriaResponseDTO(e.getSubcategoria().getId(), e.getSubcategoria().getNome(), e.getSubcategoria().isAtivo()) : null,
                    e.getDataLancamento(),
                    e.getDataVencimento(),
                    e.getDataEfetivacao(),
                    e.getStatus(),
                    e.getObservacoes(),
                    e.getTipoRecorrencia(),
                    e.getParcelaAtual(),
                    e.getTotalParcelas(),
                    e.getGrupoParcelamentoId(),
                    e.getRecorrenciaId(),
                    e.getCompetenciaMensal(),
                    e.getCartaoCreditoId(),
                    e.getFaturaId(),
                    e.getPagamentoFaturaId(),
                    e.getDocumentoFiscalId(),
                    e.getValorRecebidoExibicao(),
                    e.getSaldoRestante()
            );
        });

        when(recorrenciaMapper.toResponseDTO(any(RecorrenciaDespesa.class))).thenAnswer(inv -> {
            RecorrenciaDespesa r = inv.getArgument(0);
            return new RecorrenciaDespesaResponseDTO(
                    r.getId(),
                    r.getDescricao(),
                    r.getValorMensal(),
                    r.getConta() != null ? new ContaResponseDTO(r.getConta().getId(), r.getConta().getNome(), r.getConta().getSaldoInicial(), r.getConta().getSaldoAtual(), r.getConta().getDataCriacao(), r.getConta().isPadrao(), r.getConta().isAtivo()) : null,
                    r.getCategoria() != null ? new CategoriaResponseDTO(r.getCategoria().getId(), r.getCategoria().getNome(), r.getCategoria().isAtivo(), null) : null,
                    r.getSubcategoria() != null ? new SubcategoriaResponseDTO(r.getSubcategoria().getId(), r.getSubcategoria().getNome(), r.getSubcategoria().isAtivo()) : null,
                    r.getObservacoes(),
                    r.getPrimeiroVencimento(),
                    r.getDiaVencimento(),
                    r.isAtivo(),
                    r.getCompetenciaEncerramento()
            );
        });
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(LocalDate dataInicial) {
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
