package meufinanceiro_api.financeiro.service;

import meufinanceiro_api.faturamento.repository.FaturaRepository;
import meufinanceiro_api.faturamento.service.CartaoCreditoService;
import meufinanceiro_api.faturamento.service.FaturaService;
import meufinanceiro_api.faturamento.service.FaturamentoConsultaService;
import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.domain.RecebimentoReceita;
import meufinanceiro_api.financeiro.domain.RecebimentoReceitaAuditoria;
import meufinanceiro_api.financeiro.domain.Recorrencia;
import meufinanceiro_api.financeiro.domain.RecorrenciaExcecao;
import meufinanceiro_api.financeiro.domain.RecorrenciaVigencia;
import meufinanceiro_api.financeiro.domain.Subcategoria;
import meufinanceiro_api.financeiro.dto.CategoriaResponseDTO;
import meufinanceiro_api.financeiro.dto.ContaResponseDTO;
import meufinanceiro_api.financeiro.dto.EncerrarRecorrenciaRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoResponseDTO;
import meufinanceiro_api.financeiro.dto.LancamentoUpdateDTO;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaOperacaoResponseDTO;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaResponseDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaResponseDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaUpdateDTO;
import meufinanceiro_api.financeiro.dto.SubcategoriaResponseDTO;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoAjusteLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.enums.TipoRecorrencia;
import meufinanceiro_api.financeiro.enums.TipoValorParcelamento;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.mapper.LancamentoMapper;
import meufinanceiro_api.financeiro.mapper.RecebimentoReceitaMapper;
import meufinanceiro_api.financeiro.mapper.RecorrenciaMapper;
import meufinanceiro_api.financeiro.repository.CategoriaRepository;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.RecebimentoReceitaAuditoriaRepository;
import meufinanceiro_api.financeiro.repository.RecebimentoReceitaRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaExcecaoRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaVigenciaRepository;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class RecorrenciaServiceTest {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");

    private final RecorrenciaRepository recorrenciaRepository = mock(RecorrenciaRepository.class);
    private final RecorrenciaVigenciaRepository vigenciaRepository = mock(RecorrenciaVigenciaRepository.class);
    private final RecorrenciaExcecaoRepository excecaoRepository = mock(RecorrenciaExcecaoRepository.class);
    private final LancamentoRepository lancamentoRepository = mock(LancamentoRepository.class);
    private final ContaRepository contaRepository = mock(ContaRepository.class);
    private final CategoriaRepository categoriaRepository = mock(CategoriaRepository.class);
    private final SubcategoriaRepository subcategoriaRepository = mock(SubcategoriaRepository.class);
    private final FaturaRepository faturaRepository = mock(FaturaRepository.class);
    private final RecebimentoReceitaRepository recebimentoReceitaRepository = mock(RecebimentoReceitaRepository.class);
    private final RecebimentoReceitaAuditoriaRepository auditoriaRepository = mock(RecebimentoReceitaAuditoriaRepository.class);
    private final LancamentoMapper lancamentoMapper = mock(LancamentoMapper.class);
    private final RecorrenciaMapper recorrenciaMapper = mock(RecorrenciaMapper.class);
    private final RecebimentoReceitaMapper recebimentoReceitaMapper = mock(RecebimentoReceitaMapper.class);

    private final MutableClock clock = new MutableClock(LocalDate.of(2026, 1, 10));

    private RecorrenciaGeradorService geradorService;
    private RecorrenciaService recorrenciaService;
    private LancamentoNormalStrategy normalStrategy;
    private LancamentoCreditoStrategy creditoStrategy;
    private LancamentoService lancamentoService;
    private RecebimentoReceitaService recebimentoReceitaService;

    private final Map<Long, Recorrencia> regrasEmMemoria = new LinkedHashMap<>();
    private final Map<Long, RecorrenciaVigencia> vigenciasEmMemoria = new LinkedHashMap<>();
    private final Map<Long, Lancamento> lancamentosEmMemoria = new LinkedHashMap<>();
    private final Map<Long, RecebimentoReceita> recebimentosEmMemoria = new LinkedHashMap<>();
    private final List<RecorrenciaExcecao> excecoesEmMemoria = new ArrayList<>();
    private final AtomicLong seqRegra = new AtomicLong(1L);
    private final AtomicLong seqVigencia = new AtomicLong(500L);
    private final AtomicLong seqLancamento = new AtomicLong(100L);
    private final AtomicLong seqExcecao = new AtomicLong(1000L);
    private final AtomicLong seqRecebimento = new AtomicLong(2000L);

    private Conta contaPadrao;
    private Conta contaSecundaria;
    private Categoria categoriaMoradia;
    private Subcategoria subcategoriaAluguel;

    @BeforeEach
    void setUp() {
        regrasEmMemoria.clear();
        vigenciasEmMemoria.clear();
        lancamentosEmMemoria.clear();
        recebimentosEmMemoria.clear();
        excecoesEmMemoria.clear();
        seqRegra.set(1L);
        seqVigencia.set(500L);
        seqLancamento.set(100L);
        seqExcecao.set(1000L);
        seqRecebimento.set(2000L);
        clock.setDate(LocalDate.of(2026, 1, 10));

        geradorService = new RecorrenciaGeradorService(
                recorrenciaRepository, vigenciaRepository, excecaoRepository, lancamentoRepository, clock);
        recorrenciaService = new RecorrenciaService(
                recorrenciaRepository, vigenciaRepository, excecaoRepository, lancamentoRepository,
                contaRepository, categoriaRepository, subcategoriaRepository,
                recorrenciaMapper, geradorService);
        normalStrategy = new LancamentoNormalStrategy(
                lancamentoRepository, contaRepository, categoriaRepository,
                subcategoriaRepository, lancamentoMapper, recorrenciaService, recebimentoReceitaRepository);
        creditoStrategy = new LancamentoCreditoStrategy(
                lancamentoRepository, contaRepository, categoriaRepository,
                subcategoriaRepository, lancamentoMapper,
                mock(CartaoCreditoService.class), mock(FaturaService.class));
        lancamentoService = new LancamentoService(
                lancamentoRepository, contaRepository,
                new FaturamentoConsultaService(mock(meufinanceiro_api.faturamento.repository.CartaoCreditoRepository.class), faturaRepository, mock(meufinanceiro_api.faturamento.repository.PagamentoFaturaRepository.class)),
                lancamentoMapper, List.of(normalStrategy, creditoStrategy));
        recebimentoReceitaService = new RecebimentoReceitaService(
                lancamentoRepository, contaRepository, recebimentoReceitaRepository,
                auditoriaRepository, recebimentoReceitaMapper, lancamentoMapper);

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
        when(contaRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(contaPadrao));
        when(contaRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(contaSecundaria));
        when(contaRepository.save(any(Conta.class))).thenAnswer(inv -> inv.getArgument(0));
        when(categoriaRepository.findById(10L)).thenReturn(Optional.of(categoriaMoradia));
        when(subcategoriaRepository.findById(20L)).thenReturn(Optional.of(subcategoriaAluguel));

        configurarRepositoriosEmMemoria();
        configurarMappers();
    }

    @Test
    void deveGerarRegraE12MesesNaCriacaoComFuturosPendentesSemAlterarSaldo() {
        LancamentoRequestDTO dto = criarFixoMensalRequest(
                TipoLancamento.DESPESA,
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

        Recorrencia regra = regrasEmMemoria.values().iterator().next();
        assertEquals(TipoLancamento.DESPESA, regra.getTipo());
        assertEquals("Aluguel", regra.getDescricao());
        assertEquals(new BigDecimal("1500.00"), regra.getValorMensal());
        assertEquals(LocalDate.of(2026, 1, 15), regra.getPrimeiroVencimento());
        assertEquals(15, regra.getDiaVencimento());
        assertTrue(regra.isAtivo());

        assertEquals("2026-01", criados.get(0).competenciaMensal());
        assertEquals("2026-12", criados.get(11).competenciaMensal());
        for (LancamentoResponseDTO item : criados) {
            assertEquals(TipoLancamento.DESPESA, item.tipo());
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
                TipoLancamento.DESPESA,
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
    void deveCriarReceitaFixaMensalComFuturosPendentesSemCreditarSaldo() {
        LancamentoRequestDTO dto = criarFixoMensalRequest(
                TipoLancamento.RECEITA,
                "Salário",
                new BigDecimal("8000.00"),
                LocalDate.of(2026, 1, 5),
                StatusLancamento.PENDENTE,
                null
        );

        List<LancamentoResponseDTO> criados = lancamentoService.criarLancamentos(dto);

        assertEquals(12, criados.size());
        assertEquals(1, regrasEmMemoria.size());
        assertEquals(new BigDecimal("5000.00"), contaPadrao.getSaldoAtual());

        Recorrencia regra = regrasEmMemoria.values().iterator().next();
        assertEquals(TipoLancamento.RECEITA, regra.getTipo());
        assertEquals("Salário", regra.getDescricao());
        assertEquals(new BigDecimal("8000.00"), regra.getValorMensal());

        for (LancamentoResponseDTO item : criados) {
            assertEquals(TipoLancamento.RECEITA, item.tipo());
            assertEquals(TipoRecorrencia.FIXO_MENSAL, item.tipoRecorrencia());
            assertEquals(StatusLancamento.PENDENTE, item.status());
            assertNull(item.dataEfetivacao());
            assertEquals(BigDecimal.ZERO, item.valorRecebido());
            assertEquals(new BigDecimal("8000.00"), item.saldoRestante());
        }
    }

    @Test
    void deveCriarReceitaFixaMensalComPrimeiroMesRecebidoCreditandoUmaUnicaVez() {
        // Via POST /api/lancamentos
        LancamentoRequestDTO dto = criarFixoMensalRequest(
                TipoLancamento.RECEITA,
                "Salário Empresa A",
                new BigDecimal("7000.00"),
                LocalDate.of(2026, 1, 5),
                StatusLancamento.EFETIVADO,
                LocalDate.of(2026, 1, 5)
        );

        List<LancamentoResponseDTO> criados = lancamentoService.criarLancamentos(dto);

        assertEquals(12, criados.size());
        assertEquals(StatusLancamento.EFETIVADO, criados.get(0).status());
        assertEquals(LocalDate.of(2026, 1, 5), criados.get(0).dataEfetivacao());
        assertEquals(new BigDecimal("12000.00"), contaPadrao.getSaldoAtual());

        for (int i = 1; i < criados.size(); i++) {
            assertEquals(StatusLancamento.PENDENTE, criados.get(i).status());
            assertNull(criados.get(i).dataEfetivacao());
        }

        // Via POST /api/recorrencias
        RecorrenciaResponseDTO regraDireta = recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.RECEITA,
                "Salário Empresa B",
                new BigDecimal("3000.00"),
                2L,
                10L,
                null,
                "Segundo vínculo",
                LocalDate.of(2026, 1, 10),
                LocalDate.of(2026, 1, 10),
                10,
                true,
                LocalDate.of(2026, 1, 10)
        ));

        assertEquals(TipoLancamento.RECEITA, regraDireta.tipo());
        assertEquals(new BigDecimal("5000.00"), contaSecundaria.getSaldoAtual());

        List<Lancamento> ocorrenciasB = lancamentosEmMemoria.values().stream()
                .filter(l -> regraDireta.id().equals(l.getRecorrenciaId()))
                .sorted(Comparator.comparing(Lancamento::getCompetenciaMensal))
                .toList();
        assertEquals(12, ocorrenciasB.size());
        assertEquals(StatusLancamento.EFETIVADO, ocorrenciasB.get(0).getStatus());
        for (int i = 1; i < ocorrenciasB.size(); i++) {
            assertEquals(StatusLancamento.PENDENTE, ocorrenciasB.get(i).getStatus());
            assertEquals(TipoLancamento.RECEITA, ocorrenciasB.get(i).getTipo());
        }
    }

    @Test
    void deveRenovarJanelaDeReceitaFixaMensalSemDuplicidadeESemAlterarSaldo() {
        RecorrenciaResponseDTO salario = recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.RECEITA,
                "Salário",
                new BigDecimal("9000.00"),
                1L,
                10L,
                20L,
                "Pagamento mensal",
                LocalDate.of(2026, 1, 5),
                LocalDate.of(2026, 1, 5),
                5,
                false,
                null
        ));

        assertEquals(12, lancamentosEmMemoria.size());
        assertEquals(new BigDecimal("5000.00"), contaPadrao.getSaldoAtual());

        clock.setDate(LocalDate.of(2026, 2, 1));
        int geradosPrimeira = recorrenciaService.renovarJanelasAtivas();
        int geradosSegunda = recorrenciaService.renovarJanelasAtivas();

        assertEquals(1, geradosPrimeira);
        assertEquals(0, geradosSegunda);
        assertEquals(13, lancamentosEmMemoria.size());
        assertEquals(new BigDecimal("5000.00"), contaPadrao.getSaldoAtual());

        Lancamento jan2027 = lancamentosEmMemoria.values().stream()
                .filter(l -> salario.id().equals(l.getRecorrenciaId()) && "2027-01".equals(l.getCompetenciaMensal()))
                .findFirst()
                .orElseThrow();
        assertEquals(TipoLancamento.RECEITA, jan2027.getTipo());
        assertEquals(StatusLancamento.PENDENTE, jan2027.getStatus());
        assertEquals(new BigDecimal("9000.00"), jan2027.getValor());
        assertNull(jan2027.getDataEfetivacao());
    }

    @Test
    void deveReajustarSalarioPreservandoRecebidosEParcialmenteRecebidos() {
        List<LancamentoResponseDTO> criados = lancamentoService.criarLancamentos(criarFixoMensalRequest(
                TipoLancamento.RECEITA,
                "Salário",
                new BigDecimal("5000.00"),
                LocalDate.of(2026, 1, 31),
                StatusLancamento.EFETIVADO,
                LocalDate.of(2026, 1, 31)
        ));

        Long recorrenciaId = criados.get(0).recorrenciaId();
        // Mês 2 (2026-02) recebido integralmente via efetivar
        lancamentoService.efetivar(criados.get(1).id(), LocalDate.of(2026, 2, 28));
        // Mês 3 (2026-03) parcialmente recebido (R$ 2.000 de R$ 5.000 -> permanece PENDENTE!)
        RecebimentoReceitaOperacaoResponseDTO parcial = recebimentoReceitaService.registrarRecebimento(
                criados.get(2).id(),
                new RecebimentoReceitaRequestDTO(
                        new BigDecimal("2000.00"),
                        1L,
                        LocalDate.of(2026, 3, 15),
                        "Adiantamento salarial",
                        false
                )
        );
        assertEquals(StatusLancamento.PENDENTE, parcial.status());
        assertEquals(new BigDecimal("2000.00"), parcial.totalRecebido());

        // Reajusta salário a partir de 2026-03 para R$ 6.500,00 na conta 2, dia 31
        recorrenciaService.atualizarAPartirDeCompetencia(
                recorrenciaId,
                new RecorrenciaUpdateDTO(
                        "2026-03",
                        "Salário Reajustado",
                        new BigDecimal("6500.00"),
                        2L,
                        10L,
                        20L,
                        "Promoção",
                        31
                )
        );

        // Meses 1 e 2 (efetivados) preservados
        assertEquals(new BigDecimal("5000.00"), lancamentosEmMemoria.get(criados.get(0).id()).getValor());
        assertEquals(new BigDecimal("5000.00"), lancamentosEmMemoria.get(criados.get(1).id()).getValor());

        // Mês 3 (parcialmente recebido, embora PENDENTE) PRESERVADO com valor, conta e recebimentos intactos!
        Lancamento marco = lancamentosEmMemoria.get(criados.get(2).id());
        assertEquals("Salário", marco.getDescricao());
        assertEquals(new BigDecimal("5000.00"), marco.getValor());
        assertEquals(new BigDecimal("2000.00"), marco.getValorRecebidoSeguro());
        assertEquals(1L, marco.getConta().getId());
        assertEquals(StatusLancamento.PENDENTE, marco.getStatus());

        // Meses 4+ (pendentes sem recebimentos) atualizados com o novo salário e datas ajustadas ao fim do mês
        Lancamento abril = lancamentosEmMemoria.get(criados.get(3).id());
        Lancamento maio = lancamentosEmMemoria.get(criados.get(4).id());
        assertEquals("Salário Reajustado", abril.getDescricao());
        assertEquals(new BigDecimal("6500.00"), abril.getValor());
        assertEquals(2L, abril.getConta().getId());
        assertEquals(LocalDate.of(2026, 4, 30), abril.getDataVencimento());
        assertEquals(LocalDate.of(2026, 5, 31), maio.getDataVencimento());
    }

    @Test
    void deveEncerrarReceitaFixaPreservandoEfetivadasEParcialmenteRecebidas() {
        List<LancamentoResponseDTO> criados = lancamentoService.criarLancamentos(criarFixoMensalRequest(
                TipoLancamento.RECEITA,
                "Salário",
                new BigDecimal("5000.00"),
                LocalDate.of(2026, 1, 5),
                StatusLancamento.EFETIVADO,
                LocalDate.of(2026, 1, 5)
        ));

        Long recorrenciaId = criados.get(0).recorrenciaId();
        // Mês 3 (2026-03) efetivado
        lancamentoService.efetivar(criados.get(2).id(), LocalDate.of(2026, 3, 5));
        // Mês 4 (2026-04) parcialmente recebido (status PENDENTE, valorRecebido = 1500)
        recebimentoReceitaService.registrarRecebimento(
                criados.get(3).id(),
                new RecebimentoReceitaRequestDTO(
                        new BigDecimal("1500.00"),
                        1L,
                        LocalDate.of(2026, 4, 2),
                        "Parcela 1",
                        false
                )
        );

        RecorrenciaResponseDTO encerrada = recorrenciaService.encerrar(
                recorrenciaId,
                new EncerrarRecorrenciaRequestDTO("2026-03", true)
        );

        assertFalse(encerrada.ativo());
        assertEquals("2026-03", encerrada.competenciaEncerramento());

        // Devem permanecer: 2026-01 (efetivado), 2026-02 (anterior ao encerramento), 2026-03 (efetivado), 2026-04 (parcialmente recebido)
        Set<String> competenciasRestantes = lancamentosEmMemoria.values().stream()
                .map(Lancamento::getCompetenciaMensal)
                .collect(Collectors.toSet());
        assertEquals(Set.of("2026-01", "2026-02", "2026-03", "2026-04"), competenciasRestantes);

        // Renovação futura não gera novos meses
        clock.setDate(LocalDate.of(2026, 6, 1));
        assertEquals(0, recorrenciaService.renovarJanelasAtivas());
        assertEquals(4, lancamentosEmMemoria.size());
    }

    @Test
    void deveSuportarRecebimentoParcialQuitacaoEstornoEExclusaoIsoladaEmReceitaFixa() {
        List<LancamentoResponseDTO> criados = lancamentoService.criarLancamentos(criarFixoMensalRequest(
                TipoLancamento.RECEITA,
                "Salário",
                new BigDecimal("4000.00"),
                LocalDate.of(2026, 1, 5),
                StatusLancamento.PENDENTE,
                null
        ));

        Long idJan = criados.get(0).id();
        Long idFev = criados.get(1).id();
        Long idMar = criados.get(2).id();

        // 1. Recebimento parcial + quitação + estorno em Janeiro
        RecebimentoReceitaOperacaoResponseDTO r1 = recebimentoReceitaService.registrarRecebimento(
                idJan,
                new RecebimentoReceitaRequestDTO(new BigDecimal("1500.00"), 1L, LocalDate.of(2026, 1, 5), "Adiantamento", false)
        );
        assertEquals(StatusLancamento.PENDENTE, r1.status());
        assertEquals(new BigDecimal("6500.00"), contaPadrao.getSaldoAtual());

        // Bloqueia exclusão de receita fixa com recebimentos registrados
        assertThrows(RegraNegocioException.class, () -> lancamentoService.excluir(idJan, false, false));

        RecebimentoReceitaOperacaoResponseDTO r2 = recebimentoReceitaService.registrarRecebimento(
                idJan,
                new RecebimentoReceitaRequestDTO(new BigDecimal("2500.00"), 1L, LocalDate.of(2026, 1, 20), "Saldo", false)
        );
        assertEquals(StatusLancamento.EFETIVADO, r2.status());
        assertEquals(new BigDecimal("9000.00"), contaPadrao.getSaldoAtual());

        // Estorna segundo recebimento -> volta a PENDENTE e debita R$ 2.500
        LancamentoResponseDTO aposEstornoParcial = recebimentoReceitaService.estornarRecebimento(idJan, r2.recebimento().id());
        assertEquals(StatusLancamento.PENDENTE, aposEstornoParcial.status());
        assertEquals(new BigDecimal("6500.00"), contaPadrao.getSaldoAtual());

        // 2. Efetivação simples + estorno (marcarComoPendente) em Fevereiro
        LancamentoResponseDTO fevEfetivado = lancamentoService.efetivar(idFev, LocalDate.of(2026, 2, 5));
        assertEquals(StatusLancamento.EFETIVADO, fevEfetivado.status());
        assertEquals(new BigDecimal("10500.00"), contaPadrao.getSaldoAtual());

        LancamentoResponseDTO fevEstornado = lancamentoService.marcarComoPendente(idFev);
        assertEquals(StatusLancamento.PENDENTE, fevEstornado.status());
        assertNull(fevEstornado.dataEfetivacao());
        assertEquals(new BigDecimal("6500.00"), contaPadrao.getSaldoAtual());

        // 3. Exclusão isolada de Março registra exceção e impede recriação na renovação
        lancamentoService.excluir(idMar, false, false);
        assertFalse(lancamentosEmMemoria.containsKey(idMar));
        assertTrue(excecoesEmMemoria.stream().anyMatch(e -> "2026-03".equals(e.getCompetenciaMensal())));

        clock.setDate(LocalDate.of(2026, 2, 1));
        int gerados = recorrenciaService.renovarJanelasAtivas();
        assertEquals(1, gerados);
        assertFalse(lancamentosEmMemoria.values().stream().anyMatch(l -> "2026-03".equals(l.getCompetenciaMensal())));
        assertTrue(lancamentosEmMemoria.values().stream().anyMatch(l -> "2027-01".equals(l.getCompetenciaMensal())));
    }

    @Test
    void devePermitirEditarOcorrenciaIsoladaDeReceitaFixaEBloquearTrocaDeTipo() {
        List<LancamentoResponseDTO> criados = lancamentoService.criarLancamentos(criarFixoMensalRequest(
                TipoLancamento.RECEITA,
                "Salário",
                new BigDecimal("5000.00"),
                LocalDate.of(2026, 1, 5),
                StatusLancamento.PENDENTE,
                null
        ));

        Long idMar = criados.get(2).id();
        LancamentoUpdateDTO edicaoValida = new LancamentoUpdateDTO(
                TipoLancamento.RECEITA,
                "Salário + Bônus",
                new BigDecimal("6200.00"),
                null, null, null, 1L, null, 10L, 20L,
                LocalDate.of(2026, 3, 5), LocalDate.of(2026, 3, 5), null,
                StatusLancamento.PENDENTE, "Bônus trimestral", null, null
        );
        LancamentoResponseDTO atualizado = lancamentoService.atualizar(idMar, edicaoValida, false);
        assertEquals("Salário + Bônus", atualizado.descricao());
        assertEquals(new BigDecimal("6200.00"), atualizado.valor());

        LancamentoUpdateDTO trocaTipo = new LancamentoUpdateDTO(
                TipoLancamento.DESPESA,
                "Salário",
                new BigDecimal("5000.00"),
                null, null, null, 1L, null, 10L, 20L,
                LocalDate.of(2026, 3, 5), LocalDate.of(2026, 3, 5), null,
                StatusLancamento.PENDENTE, null, null, null
        );
        assertThrows(RegraNegocioException.class, () -> lancamentoService.atualizar(idMar, trocaTipo, false));
    }

    @Test
    void deveFiltrarRecorrenciasPorTipoEAtivo() {
        recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.DESPESA, "Aluguel", new BigDecimal("1500.00"),
                1L, 10L, 20L, null, LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 10), 10, false, null));
        recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.RECEITA, "Salário", new BigDecimal("8000.00"),
                1L, 10L, null, null, LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 5), 5, false, null));

        assertEquals(2, recorrenciaService.listar(null, null).size());
        assertEquals(1, recorrenciaService.listar(true, TipoLancamento.DESPESA).size());
        assertEquals(1, recorrenciaService.listar(true, TipoLancamento.RECEITA).size());
        assertEquals("Salário", recorrenciaService.listar(true, TipoLancamento.RECEITA).get(0).descricao());
    }

    @Test
    void deveRenovarJanelaAutomaticamenteQuandoNovoMesEntraNaJanela() {
        recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.DESPESA,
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
                        && l.getTipo() == TipoLancamento.DESPESA
                        && l.getStatus() == StatusLancamento.PENDENTE
                        && l.getDataEfetivacao() == null));
    }

    @Test
    void deveRecuperarMesesFaltantesAposPeriodoDeIndisponibilidade() {
        recorrenciaService.criar(new RecorrenciaRequestDTO(
                null, // compatibilidade retroativa -> assume DESPESA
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
        RecorrenciaResponseDTO criada = recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.DESPESA,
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

        recorrenciaService.atualizarAPartirDeCompetencia(
                criada.id(),
                new RecorrenciaUpdateDTO(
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

        assertEquals(new BigDecimal("100.00"), regrasEmMemoria.get(criada.id()).getValorMensal());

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
        RecorrenciaResponseDTO criada = recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.DESPESA,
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

        RecorrenciaResponseDTO encerramentoAgendado = recorrenciaService.encerrar(
                criada.id(),
                new EncerrarRecorrenciaRequestDTO("2027-03", true)
        );

        assertTrue(encerramentoAgendado.ativo());
        assertEquals("2027-03", encerramentoAgendado.competenciaEncerramento());

        clock.setDate(LocalDate.of(2026, 2, 1));
        assertEquals(1, recorrenciaService.renovarJanelasAtivas());
        assertTrue(regrasEmMemoria.get(criada.id()).isAtivo());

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
        RecorrenciaResponseDTO regra1 = recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.DESPESA, "Regra 1", new BigDecimal("100.00"), 1L, 10L, null, null,
                LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 10), 10, false, null));
        RecorrenciaResponseDTO regra2 = recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.RECEITA, "Regra 2", new BigDecimal("200.00"), 1L, 10L, null, null,
                LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 10), 10, false, null));

        clock.setDate(LocalDate.of(2026, 2, 1));
        when(recorrenciaRepository.findByIdForUpdate(regra1.id()))
                .thenThrow(new RuntimeException("Falha simulada na regra 1"));

        int totalGerado = recorrenciaService.renovarJanelasAtivas();

        assertEquals(1, totalGerado);
        assertTrue(lancamentosEmMemoria.values().stream()
                .anyMatch(l -> regra2.id().equals(l.getRecorrenciaId())
                        && "2027-01".equals(l.getCompetenciaMensal())
                        && l.getTipo() == TipoLancamento.RECEITA));
        assertFalse(lancamentosEmMemoria.values().stream()
                .anyMatch(l -> regra1.id().equals(l.getRecorrenciaId()) && "2027-01".equals(l.getCompetenciaMensal())));
    }

    @Test
    void devePreservarDiaDeVencimentoOriginalNosDias29A31AjustandoParaUltimoDiaQuandoNecessario() {
        RecorrenciaResponseDTO regraDia31 = recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.RECEITA,
                "Salário Fim do Mês",
                new BigDecimal("6000.00"),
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
        RecorrenciaResponseDTO regraDia29 = recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.DESPESA,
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
                TipoLancamento.DESPESA,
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
                TipoLancamento.DESPESA,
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
                null, null, null, 1L, null, 10L, 20L,
                LocalDate.of(2026, 3, 10), LocalDate.of(2026, 3, 12), null,
                StatusLancamento.PENDENTE, "Ajuste pontual", null, null
        );

        LancamentoResponseDTO atualizado = lancamentoService.atualizar(marco.id(), updateUnico, false);

        assertEquals("Água (vazamento)", atualizado.descricao());
        assertEquals(new BigDecimal("190.00"), atualizado.valor());
        assertEquals(recorrenciaId, atualizado.recorrenciaId());
        assertEquals("2026-03", atualizado.competenciaMensal());

        Recorrencia regra = regrasEmMemoria.get(recorrenciaId);
        assertEquals("Água", regra.getDescricao());
        assertEquals(new BigDecimal("80.00"), regra.getValorMensal());

        Lancamento abril = lancamentosEmMemoria.get(criados.get(3).id());
        assertEquals("Água", abril.getDescricao());
        assertEquals(new BigDecimal("80.00"), abril.getValor());
    }

    @Test
    void deveEditarAPartirDeCompetenciaAtualizandoPendentesPreservandoEfetivados() {
        List<LancamentoResponseDTO> criados = lancamentoService.criarLancamentos(criarFixoMensalRequest(
                TipoLancamento.DESPESA,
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
                new RecorrenciaUpdateDTO(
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
                TipoLancamento.DESPESA,
                "Academia",
                new BigDecimal("100.00"),
                LocalDate.of(2026, 1, 10),
                StatusLancamento.EFETIVADO,
                LocalDate.of(2026, 1, 10)
        ));

        Long recorrenciaId = criados.get(0).recorrenciaId();
        lancamentoService.efetivar(criados.get(1).id(), LocalDate.of(2026, 2, 10));
        lancamentoService.efetivar(criados.get(3).id(), LocalDate.of(2026, 3, 1));

        RecorrenciaResponseDTO encerrada = recorrenciaService.encerrar(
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
                TipoLancamento.DESPESA,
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
    void deveRestringirFixoMensalForaDoCartaoSemParcelamentoESemTransferencia() {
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

        LancamentoRequestDTO transferenciaFixa = new LancamentoRequestDTO(
                TipoLancamento.TRANSFERENCIA, "Aporte mensal", new BigDecimal("1000.00"),
                null, null, null, 1L, 2L, 10L, null,
                LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 5), null,
                StatusLancamento.PENDENTE, null, TipoRecorrencia.FIXO_MENSAL,
                null, null, null, null
        );
        assertThrows(RegraNegocioException.class, () -> lancamentoService.criarLancamentos(transferenciaFixa));

        assertThrows(RegraNegocioException.class, () -> recorrenciaService.criar(new RecorrenciaRequestDTO(
                TipoLancamento.TRANSFERENCIA, "Aporte mensal", new BigDecimal("1000.00"),
                1L, 10L, null, null, LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 5), 5, false, null
        )));

        LancamentoRequestDTO fixoComParcelas = new LancamentoRequestDTO(
                TipoLancamento.RECEITA, "Salário", new BigDecimal("5000.00"),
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
            TipoLancamento tipo,
            String descricao,
            BigDecimal valorMensal,
            LocalDate primeiroVencimento,
            StatusLancamento statusInicial,
            LocalDate dataEfetivacaoInicial) {
        return new LancamentoRequestDTO(
                tipo,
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
                "Lançamento mensal fixo",
                TipoRecorrencia.FIXO_MENSAL,
                null,
                null,
                null,
                null
        );
    }

    private void configurarRepositoriosEmMemoria() {
        when(recorrenciaRepository.save(any(Recorrencia.class))).thenAnswer(inv -> salvarRegraEmMemoria(inv.getArgument(0)));
        when(recorrenciaRepository.saveAndFlush(any(Recorrencia.class))).thenAnswer(inv -> salvarRegraEmMemoria(inv.getArgument(0)));

        when(recorrenciaRepository.findById(anyLong())).thenAnswer(inv ->
                Optional.ofNullable(regrasEmMemoria.get(inv.getArgument(0))));

        when(recorrenciaRepository.findByIdForUpdate(anyLong())).thenAnswer(inv ->
                Optional.ofNullable(regrasEmMemoria.get(inv.getArgument(0))));

        when(recorrenciaRepository.findIdsAtivas()).thenAnswer(inv ->
                regrasEmMemoria.values().stream()
                        .filter(Recorrencia::isAtivo)
                        .map(Recorrencia::getId)
                        .sorted()
                        .toList());

        when(recorrenciaRepository.findByFiltros(any(), any())).thenAnswer(inv -> {
            Boolean ativo = inv.getArgument(0);
            TipoLancamento tipo = inv.getArgument(1);
            return regrasEmMemoria.values().stream()
                    .filter(r -> ativo == null || r.isAtivo() == ativo)
                    .filter(r -> tipo == null || r.getTipo() == tipo)
                    .toList();
        });

        when(vigenciaRepository.save(any(RecorrenciaVigencia.class))).thenAnswer(inv -> salvarVigenciaEmMemoria(inv.getArgument(0)));
        when(vigenciaRepository.saveAndFlush(any(RecorrenciaVigencia.class))).thenAnswer(inv -> salvarVigenciaEmMemoria(inv.getArgument(0)));

        when(vigenciaRepository.findByRecorrenciaIdOrderByCompetenciaInicioAsc(anyLong())).thenAnswer(inv -> {
            Long recId = inv.getArgument(0);
            return vigenciasEmMemoria.values().stream()
                    .filter(v -> recId.equals(v.getRecorrenciaId()))
                    .sorted(Comparator.comparing(RecorrenciaVigencia::getCompetenciaInicio))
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
                anyString(), anyString(), any(BigDecimal.class), anyLong(), anyLong(), any(),
                any(LocalDate.class), any(LocalDate.class), any(), anyLong(), anyString()))
                .thenAnswer(inv -> {
                    String tipoStr = inv.getArgument(0);
                    Long recId = inv.getArgument(9);
                    String comp = inv.getArgument(10);
                    boolean existe = lancamentosEmMemoria.values().stream()
                            .anyMatch(l -> recId.equals(l.getRecorrenciaId()) && comp.equals(l.getCompetenciaMensal()));
                    if (existe) {
                        return 0;
                    }
                    Lancamento novo = new Lancamento();
                    novo.setTipo(TipoLancamento.valueOf(tipoStr));
                    novo.setDescricao(inv.getArgument(1));
                    BigDecimal val = inv.getArgument(2);
                    novo.setValor(val);
                    novo.setValorOriginal(val);
                    novo.setTipoAjuste(TipoAjusteLancamento.NENHUM);
                    novo.setValorAjuste(LancamentoAjusteCalculator.ZERO_MONETARIO);
                    Long contaId = inv.getArgument(3);
                    novo.setConta(contaId.equals(2L) ? contaSecundaria : contaPadrao);
                    novo.setCategoria(categoriaMoradia);
                    Long subId = inv.getArgument(5);
                    novo.setSubcategoria(subId != null ? subcategoriaAluguel : null);
                    novo.setDataLancamento(inv.getArgument(6));
                    novo.setDataVencimento(inv.getArgument(7));
                    novo.setDataEfetivacao(null);
                    novo.setStatus(StatusLancamento.PENDENTE);
                    novo.setObservacoes(inv.getArgument(8));
                    novo.setTipoRecorrencia(TipoRecorrencia.FIXO_MENSAL);
                    novo.setRecorrenciaId(recId);
                    novo.setCompetenciaMensal(comp);
                    novo.setValorRecebido(BigDecimal.ZERO);
                    salvarLancamentoEmMemoria(novo);
                    return 1;
                });

        when(lancamentoRepository.findById(anyLong())).thenAnswer(inv ->
                Optional.ofNullable(lancamentosEmMemoria.get(inv.getArgument(0))));

        when(lancamentoRepository.findByIdForUpdate(anyLong())).thenAnswer(inv ->
                Optional.ofNullable(lancamentosEmMemoria.get(inv.getArgument(0))));

        when(lancamentoRepository.findCompetenciasByRecorrenciaId(anyLong())).thenAnswer(inv -> {
            Long recId = inv.getArgument(0);
            return lancamentosEmMemoria.values().stream()
                    .filter(l -> recId.equals(l.getRecorrenciaId()) && l.getCompetenciaMensal() != null)
                    .map(Lancamento::getCompetenciaMensal)
                    .collect(Collectors.toSet());
        });

        when(lancamentoRepository.findPendentesSemRecebimentosParaRecorrenciaAPartirDe(
                anyLong(), any(StatusLancamento.class), anyString())).thenAnswer(inv -> {
            Long recId = inv.getArgument(0);
            StatusLancamento status = inv.getArgument(1);
            String compInicio = inv.getArgument(2);
            return lancamentosEmMemoria.values().stream()
                    .filter(l -> recId.equals(l.getRecorrenciaId())
                            && l.getStatus() == status
                            && !l.possuiRecebimentosRegistrados()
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
                    .map(RecorrenciaExcecao::getCompetenciaMensal)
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
            RecorrenciaExcecao exc = new RecorrenciaExcecao(recId, comp);
            exc.setId(seqExcecao.getAndIncrement());
            excecoesEmMemoria.add(exc);
            return 1;
        });

        when(recebimentoReceitaRepository.save(any(RecebimentoReceita.class))).thenAnswer(inv -> {
            RecebimentoReceita r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId(seqRecebimento.getAndIncrement());
            }
            recebimentosEmMemoria.put(r.getId(), r);
            return r;
        });

        when(recebimentoReceitaRepository.findByIdAndLancamentoId(anyLong(), anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            Long lancId = inv.getArgument(1);
            RecebimentoReceita r = recebimentosEmMemoria.get(id);
            if (r != null && r.getLancamento() != null && lancId.equals(r.getLancamento().getId())) {
                return Optional.of(r);
            }
            return Optional.empty();
        });

        doAnswer(inv -> {
            RecebimentoReceita r = inv.getArgument(0);
            recebimentosEmMemoria.remove(r.getId());
            return null;
        }).when(recebimentoReceitaRepository).delete(any(RecebimentoReceita.class));

        when(auditoriaRepository.save(any(RecebimentoReceitaAuditoria.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private Recorrencia salvarRegraEmMemoria(Recorrencia regra) {
        if (regra.getId() == null) {
            regra.setId(seqRegra.getAndIncrement());
        }
        regrasEmMemoria.put(regra.getId(), regra);
        return regra;
    }

    private RecorrenciaVigencia salvarVigenciaEmMemoria(RecorrenciaVigencia vigencia) {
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
                    e.getCategoria() != null ? new CategoriaResponseDTO(e.getCategoria().getId(), e.getCategoria().getNome(), e.getCategoria().isAtivo(), e.getCategoria().isIncluirNaProjecaoRenda(), null) : null,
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

        when(recorrenciaMapper.toResponseDTO(any(Recorrencia.class))).thenAnswer(inv -> {
            Recorrencia r = inv.getArgument(0);
            return new RecorrenciaResponseDTO(
                    r.getId(),
                    r.getTipo(),
                    r.getDescricao(),
                    r.getValorMensal(),
                    r.getConta() != null ? new ContaResponseDTO(r.getConta().getId(), r.getConta().getNome(), r.getConta().getSaldoInicial(), r.getConta().getSaldoAtual(), r.getConta().getDataCriacao(), r.getConta().isPadrao(), r.getConta().isAtivo()) : null,
                    r.getCategoria() != null ? new CategoriaResponseDTO(r.getCategoria().getId(), r.getCategoria().getNome(), r.getCategoria().isAtivo(), r.getCategoria().isIncluirNaProjecaoRenda(), null) : null,
                    r.getSubcategoria() != null ? new SubcategoriaResponseDTO(r.getSubcategoria().getId(), r.getSubcategoria().getNome(), r.getSubcategoria().isAtivo()) : null,
                    r.getObservacoes(),
                    r.getPrimeiroVencimento(),
                    r.getDiaVencimento(),
                    r.isAtivo(),
                    r.getCompetenciaEncerramento()
            );
        });

        when(recebimentoReceitaMapper.toResponseDTO(any(RecebimentoReceita.class))).thenAnswer(inv -> {
            RecebimentoReceita r = inv.getArgument(0);
            return new RecebimentoReceitaResponseDTO(
                    r.getId(),
                    r.getLancamento().getId(),
                    r.getConta().getId(),
                    r.getConta().getNome(),
                    r.getValor(),
                    r.getDataRecebimento(),
                    r.getObservacoes(),
                    r.getValorPrevistoAnterior(),
                    r.getValorPrevistoPosterior(),
                    r.getValorExcedenteSeguro()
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
