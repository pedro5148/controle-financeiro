package meufinanceiro_api.financeiro.service;

import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.dto.EfetivacaoLancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoRequestDTO;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LancamentoAjusteTest {

    private final LancamentoRepository lancamentoRepository = mock(LancamentoRepository.class);
    private final ContaRepository contaRepository = mock(ContaRepository.class);
    private final CategoriaRepository categoriaRepository = mock(CategoriaRepository.class);
    private final SubcategoriaRepository subcategoriaRepository = mock(SubcategoriaRepository.class);
    private final LancamentoMapper lancamentoMapper = mock(LancamentoMapper.class);

    private final RecorrenciaDespesaService recorrenciaDespesaService = mock(RecorrenciaDespesaService.class);

    private final LancamentoNormalStrategy strategy = new LancamentoNormalStrategy(
            lancamentoRepository,
            contaRepository,
            categoriaRepository,
            subcategoriaRepository,
            lancamentoMapper,
            recorrenciaDespesaService
    );

    private final LancamentoService service = new LancamentoService(
            lancamentoRepository,
            contaRepository,
            null,
            lancamentoMapper,
            List.of(strategy)
    );

    private Conta contaPrincipal;
    private Categoria categoriaAlimentacao;

    @BeforeEach
    void setUp() {
        contaPrincipal = spy(new Conta());
        contaPrincipal.setId(1L);
        contaPrincipal.setNome("Conta Corrente");
        contaPrincipal.setSaldoInicial(new BigDecimal("1000.00"));
        contaPrincipal.setSaldoAtual(new BigDecimal("1000.00"));
        contaPrincipal.setAtivo(true);

        categoriaAlimentacao = new Categoria();
        categoriaAlimentacao.setId(10L);
        categoriaAlimentacao.setNome("Alimentação");
        categoriaAlimentacao.setAtivo(true);

        when(contaRepository.findById(1L)).thenReturn(Optional.of(contaPrincipal));
        when(categoriaRepository.findById(10L)).thenReturn(Optional.of(categoriaAlimentacao));
        when(lancamentoRepository.save(any(Lancamento.class))).thenAnswer(inv -> inv.getArgument(0));
        when(lancamentoRepository.saveAndFlush(any(Lancamento.class))).thenAnswer(inv -> inv.getArgument(0));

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
    void deveRecalcularValorComDescontoEDebitarApenasTotalFinalNaCriacao() {
        LancamentoRequestDTO dto = criarDespesaRequest(
                new BigDecimal("999.99"), // valor divergente enviado pelo cliente deve ser ignorado/recalculado
                new BigDecimal("100.00"),
                TipoAjusteLancamento.DESCONTO,
                new BigDecimal("10.55"),
                StatusLancamento.EFETIVADO
        );

        List<LancamentoResponseDTO> criados = strategy.processar(dto);

        assertEquals(1, criados.size());
        LancamentoResponseDTO salvo = criados.get(0);
        assertEquals(new BigDecimal("89.45"), salvo.valor());
        assertEquals(new BigDecimal("100.00"), salvo.valorOriginal());
        assertEquals(TipoAjusteLancamento.DESCONTO, salvo.tipoAjuste());
        assertEquals(new BigDecimal("10.55"), salvo.valorAjuste());
        assertEquals(new BigDecimal("910.55"), contaPrincipal.getSaldoAtual());
        verify(contaPrincipal).debitar(new BigDecimal("89.45"));
    }

    @Test
    void deveRecalcularValorComEncargoEDebitarApenasTotalFinalNaCriacao() {
        LancamentoRequestDTO dto = criarDespesaRequest(
                new BigDecimal("100.00"),
                new BigDecimal("100.00"),
                TipoAjusteLancamento.ENCARGO,
                new BigDecimal("12.34"),
                StatusLancamento.EFETIVADO
        );

        LancamentoResponseDTO salvo = strategy.processar(dto).get(0);

        assertEquals(new BigDecimal("112.34"), salvo.valor());
        assertEquals(new BigDecimal("100.00"), salvo.valorOriginal());
        assertEquals(TipoAjusteLancamento.ENCARGO, salvo.tipoAjuste());
        assertEquals(new BigDecimal("12.34"), salvo.valorAjuste());
        assertEquals(new BigDecimal("887.66"), contaPrincipal.getSaldoAtual());
    }

    @Test
    void deveUsarAjusteZeroQuandoTipoAjusteForNenhum() {
        LancamentoRequestDTO dto = criarDespesaRequest(
                new BigDecimal("100.00"),
                new BigDecimal("100.00"),
                TipoAjusteLancamento.NENHUM,
                new BigDecimal("15.00"), // mesmo com valor preenchido, NENHUM zera o ajuste
                StatusLancamento.EFETIVADO
        );

        LancamentoResponseDTO salvo = strategy.processar(dto).get(0);

        assertEquals(new BigDecimal("100.00"), salvo.valor());
        assertEquals(new BigDecimal("100.00"), salvo.valorOriginal());
        assertEquals(TipoAjusteLancamento.NENHUM, salvo.tipoAjuste());
        assertEquals(new BigDecimal("0.00"), salvo.valorAjuste());
        assertEquals(new BigDecimal("900.00"), contaPrincipal.getSaldoAtual());
    }

    @Test
    void deveAtualizarSaldoPelaDiferencaAoEditarDespesaPaga() {
        Lancamento existente = new Lancamento();
        existente.setId(50L);
        existente.setTipo(TipoLancamento.DESPESA);
        existente.setDescricao("Mercado");
        existente.setValor(new BigDecimal("90.00"));
        existente.setValorOriginal(new BigDecimal("100.00"));
        existente.setTipoAjuste(TipoAjusteLancamento.DESCONTO);
        existente.setValorAjuste(new BigDecimal("10.00"));
        existente.setConta(contaPrincipal);
        existente.setCategoria(categoriaAlimentacao);
        existente.setDataLancamento(LocalDate.of(2026, 12, 2));
        existente.setDataVencimento(LocalDate.of(2026, 12, 2));
        existente.setDataEfetivacao(LocalDate.of(2026, 12, 2));
        existente.setStatus(StatusLancamento.EFETIVADO);

        // Saldo inicial já considerando os R$ 90,00 pagos
        contaPrincipal.setSaldoAtual(new BigDecimal("910.00"));

        // 1) Muda para encargo de R$ 5,00 -> novo total R$ 105,00 (diferença = +15,00 -> debita 15,00)
        LancamentoUpdateDTO paraEncargo = criarDespesaUpdate(
                new BigDecimal("105.00"),
                new BigDecimal("100.00"),
                TipoAjusteLancamento.ENCARGO,
                new BigDecimal("5.00"),
                StatusLancamento.EFETIVADO
        );

        LancamentoResponseDTO atualizado1 = strategy.atualizar(existente, paraEncargo, false);

        assertEquals(new BigDecimal("105.00"), atualizado1.valor());
        assertEquals(new BigDecimal("895.00"), contaPrincipal.getSaldoAtual());
        verify(contaPrincipal).debitar(new BigDecimal("15.00"));
        verify(contaPrincipal, never()).creditar(any());

        // 2) Muda para desconto de R$ 20,00 -> novo total R$ 80,00 (diferença = -25,00 -> credita 25,00)
        LancamentoUpdateDTO paraDescontoMaior = criarDespesaUpdate(
                new BigDecimal("80.00"),
                new BigDecimal("100.00"),
                TipoAjusteLancamento.DESCONTO,
                new BigDecimal("20.00"),
                StatusLancamento.EFETIVADO
        );

        LancamentoResponseDTO atualizado2 = strategy.atualizar(existente, paraDescontoMaior, false);

        assertEquals(new BigDecimal("80.00"), atualizado2.valor());
        assertEquals(new BigDecimal("920.00"), contaPrincipal.getSaldoAtual());
        verify(contaPrincipal).creditar(new BigDecimal("25.00"));

        // 3) Altera valorOriginal e ajuste mantendo o mesmo total final (R$ 80,00) -> não altera saldo
        LancamentoUpdateDTO mesmoTotal = criarDespesaUpdate(
                new BigDecimal("80.00"),
                new BigDecimal("75.00"),
                TipoAjusteLancamento.ENCARGO,
                new BigDecimal("5.00"),
                StatusLancamento.EFETIVADO
        );

        LancamentoResponseDTO atualizado3 = strategy.atualizar(existente, mesmoTotal, false);

        assertEquals(new BigDecimal("80.00"), atualizado3.valor());
        assertEquals(new BigDecimal("920.00"), contaPrincipal.getSaldoAtual());
    }

    @Test
    void deveValidarRegrasDeDescontoLimitePrecisaoETipoPermitido() {
        // Desconto igual ao valor original -> rejeitar
        LancamentoRequestDTO descontoIgualOriginal = criarDespesaRequest(
                new BigDecimal("100.00"),
                new BigDecimal("100.00"),
                TipoAjusteLancamento.DESCONTO,
                new BigDecimal("100.00"),
                StatusLancamento.PENDENTE
        );
        assertThrows(RegraNegocioException.class, () -> strategy.processar(descontoIgualOriginal));

        // Mais de duas casas decimais -> rejeitar
        LancamentoRequestDTO tresCasasDecimais = criarDespesaRequest(
                new BigDecimal("99.00"),
                new BigDecimal("100.00"),
                TipoAjusteLancamento.DESCONTO,
                new BigDecimal("1.005"),
                StatusLancamento.PENDENTE
        );
        assertThrows(RegraNegocioException.class, () -> strategy.processar(tresCasasDecimais));

        // Total acima de R$ 999.999.999.999,99 -> rejeitar
        LancamentoRequestDTO acimaDoLimite = criarDespesaRequest(
                new BigDecimal("999999999999.99"),
                new BigDecimal("999999999999.90"),
                TipoAjusteLancamento.ENCARGO,
                new BigDecimal("0.10"),
                StatusLancamento.PENDENTE
        );
        assertThrows(RegraNegocioException.class, () -> strategy.processar(acimaDoLimite));

        // Ajuste em RECEITA -> rejeitar
        LancamentoRequestDTO ajusteEmReceita = new LancamentoRequestDTO(
                TipoLancamento.RECEITA,
                "Salário",
                new BigDecimal("900.00"),
                new BigDecimal("1000.00"),
                TipoAjusteLancamento.DESCONTO,
                new BigDecimal("100.00"),
                1L,
                null,
                10L,
                null,
                LocalDate.of(2026, 12, 2),
                LocalDate.of(2026, 12, 2),
                null,
                StatusLancamento.PENDENTE,
                null,
                TipoRecorrencia.NENHUMA,
                null,
                null,
                null,
                null
        );
        assertThrows(RegraNegocioException.class, () -> strategy.processar(ajusteEmReceita));
    }

    @Test
    void devePreservarMetadadosNaBaixaRapidaSemAlteracaoDeValorEReconciliarQuandoValorMudar() {
        Lancamento pendente = new Lancamento();
        pendente.setId(80L);
        pendente.setTipo(TipoLancamento.DESPESA);
        pendente.setDescricao("Energia");
        pendente.setValor(new BigDecimal("90.00"));
        pendente.setValorOriginal(new BigDecimal("100.00"));
        pendente.setTipoAjuste(TipoAjusteLancamento.DESCONTO);
        pendente.setValorAjuste(new BigDecimal("10.00"));
        pendente.setConta(contaPrincipal);
        pendente.setCategoria(categoriaAlimentacao);
        pendente.setDataLancamento(LocalDate.of(2026, 12, 2));
        pendente.setDataVencimento(LocalDate.of(2026, 12, 2));
        pendente.setStatus(StatusLancamento.PENDENTE);

        when(lancamentoRepository.findById(80L)).thenReturn(Optional.of(pendente));

        // Baixa rápida enviando o mesmo valor (90.00) -> preserva metadados e debita 90.00
        EfetivacaoLancamentoRequestDTO mesmoValor = new EfetivacaoLancamentoRequestDTO(
                new BigDecimal("90.00"), 1L, null, LocalDate.of(2026, 12, 2));
        LancamentoResponseDTO efetivado = service.efetivar(80L, LocalDate.of(2026, 12, 2), mesmoValor);

        assertEquals(new BigDecimal("90.00"), efetivado.valor());
        assertEquals(new BigDecimal("100.00"), efetivado.valorOriginal());
        assertEquals(TipoAjusteLancamento.DESCONTO, efetivado.tipoAjuste());
        assertEquals(new BigDecimal("10.00"), efetivado.valorAjuste());
        assertEquals(new BigDecimal("910.00"), contaPrincipal.getSaldoAtual());

        // Estorna para pendente (devolve 90.00) e efetiva alterando valor para 95.00 -> reconcilia metadados
        service.marcarComoPendente(80L);
        assertEquals(new BigDecimal("1000.00"), contaPrincipal.getSaldoAtual());

        EfetivacaoLancamentoRequestDTO valorAlterado = new EfetivacaoLancamentoRequestDTO(
                new BigDecimal("95.00"), 1L, null, LocalDate.of(2026, 12, 2));
        LancamentoResponseDTO reconciliado = service.efetivar(80L, LocalDate.of(2026, 12, 2), valorAlterado);

        assertEquals(new BigDecimal("95.00"), reconciliado.valor());
        assertEquals(new BigDecimal("95.00"), reconciliado.valorOriginal());
        assertEquals(TipoAjusteLancamento.NENHUM, reconciliado.tipoAjuste());
        assertEquals(new BigDecimal("0.00"), reconciliado.valorAjuste());
        assertEquals(new BigDecimal("905.00"), contaPrincipal.getSaldoAtual());
    }

    @Test
    void deveLimparMetadadosDeAjusteAoConverterDespesaEmReceita() {
        Lancamento existente = new Lancamento();
        existente.setId(90L);
        existente.setTipo(TipoLancamento.DESPESA);
        existente.setDescricao("Lançamento");
        existente.setValor(new BigDecimal("90.00"));
        existente.setValorOriginal(new BigDecimal("100.00"));
        existente.setTipoAjuste(TipoAjusteLancamento.DESCONTO);
        existente.setValorAjuste(new BigDecimal("10.00"));
        existente.setConta(contaPrincipal);
        existente.setCategoria(categoriaAlimentacao);
        existente.setDataLancamento(LocalDate.of(2026, 12, 2));
        existente.setDataVencimento(LocalDate.of(2026, 12, 2));
        existente.setStatus(StatusLancamento.PENDENTE);

        LancamentoUpdateDTO paraReceita = new LancamentoUpdateDTO(
                TipoLancamento.RECEITA,
                "Reembolso",
                new BigDecimal("100.00"),
                null,
                null,
                null,
                1L,
                null,
                10L,
                null,
                LocalDate.of(2026, 12, 2),
                LocalDate.of(2026, 12, 2),
                null,
                StatusLancamento.PENDENTE,
                null,
                null,
                null
        );

        LancamentoResponseDTO atualizado = strategy.atualizar(existente, paraReceita, false);

        assertEquals(new BigDecimal("100.00"), atualizado.valor());
        assertNull(atualizado.valorOriginal());
        assertNull(atualizado.tipoAjuste());
        assertNull(atualizado.valorAjuste());
    }

    private LancamentoRequestDTO criarDespesaRequest(
            BigDecimal valor,
            BigDecimal valorOriginal,
            TipoAjusteLancamento tipoAjuste,
            BigDecimal valorAjuste,
            StatusLancamento status) {
        return new LancamentoRequestDTO(
                TipoLancamento.DESPESA,
                "Mercado da semana",
                valor,
                valorOriginal,
                tipoAjuste,
                valorAjuste,
                1L,
                null,
                10L,
                null,
                LocalDate.of(2026, 12, 2),
                LocalDate.of(2026, 12, 2),
                status == StatusLancamento.EFETIVADO ? LocalDate.of(2026, 12, 2) : null,
                status,
                null,
                TipoRecorrencia.NENHUMA,
                null,
                null,
                null,
                null
        );
    }

    private LancamentoUpdateDTO criarDespesaUpdate(
            BigDecimal valor,
            BigDecimal valorOriginal,
            TipoAjusteLancamento tipoAjuste,
            BigDecimal valorAjuste,
            StatusLancamento status) {
        return new LancamentoUpdateDTO(
                TipoLancamento.DESPESA,
                "Mercado da semana",
                valor,
                valorOriginal,
                tipoAjuste,
                valorAjuste,
                1L,
                null,
                10L,
                null,
                LocalDate.of(2026, 12, 2),
                LocalDate.of(2026, 12, 2),
                status == StatusLancamento.EFETIVADO ? LocalDate.of(2026, 12, 2) : null,
                status,
                null,
                null,
                null
        );
    }
}
