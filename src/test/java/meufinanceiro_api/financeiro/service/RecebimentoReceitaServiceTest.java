package meufinanceiro_api.financeiro.service;

import jakarta.persistence.EntityNotFoundException;
import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.domain.RecebimentoReceita;
import meufinanceiro_api.financeiro.domain.RecebimentoReceitaAuditoria;
import meufinanceiro_api.financeiro.dto.LancamentoResponseDTO;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaOperacaoResponseDTO;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaResponseDTO;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoEventoAuditoriaRecebimento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.mapper.LancamentoMapper;
import meufinanceiro_api.financeiro.mapper.RecebimentoReceitaMapper;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.RecebimentoReceitaAuditoriaRepository;
import meufinanceiro_api.financeiro.repository.RecebimentoReceitaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RecebimentoReceitaServiceTest {

    private LancamentoRepository lancamentoRepository;
    private ContaRepository contaRepository;
    private RecebimentoReceitaRepository recebimentoRepository;
    private RecebimentoReceitaAuditoriaRepository auditoriaRepository;
    private RecebimentoReceitaMapper recebimentoMapper;
    private LancamentoMapper lancamentoMapper;
    private RecebimentoReceitaService service;

    @BeforeEach
    void setUp() {
        lancamentoRepository = mock(LancamentoRepository.class);
        contaRepository = mock(ContaRepository.class);
        recebimentoRepository = mock(RecebimentoReceitaRepository.class);
        auditoriaRepository = mock(RecebimentoReceitaAuditoriaRepository.class);
        recebimentoMapper = mock(RecebimentoReceitaMapper.class);
        lancamentoMapper = mock(LancamentoMapper.class);

        when(recebimentoRepository.save(any(RecebimentoReceita.class))).thenAnswer(inv -> {
            RecebimentoReceita r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId(100L);
            }
            return r;
        });
        when(auditoriaRepository.save(any(RecebimentoReceitaAuditoria.class))).thenAnswer(inv -> inv.getArgument(0));
        when(lancamentoRepository.saveAndFlush(any(Lancamento.class))).thenAnswer(inv -> inv.getArgument(0));
        when(recebimentoMapper.toResponseDTO(any(RecebimentoReceita.class))).thenAnswer(inv -> {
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
                    r.getValorExcedente()
            );
        });
        when(lancamentoMapper.toResponseDTO(any(Lancamento.class))).thenAnswer(inv -> {
            Lancamento l = inv.getArgument(0);
            return new LancamentoResponseDTO(
                    l.getId(), l.getTipo(), l.getDescricao(), l.getValor(), l.getValorOriginal(),
                    l.getTipoAjuste(), l.getValorAjuste(), null, null, null, null,
                    l.getDataLancamento(), l.getDataVencimento(), l.getDataEfetivacao(),
                    l.getStatus(), l.getObservacoes(), l.getTipoRecorrencia(),
                    l.getParcelaAtual(), l.getTotalParcelas(), l.getGrupoParcelamentoId(),
                    l.getRecorrenciaId(), l.getCompetenciaMensal(), l.getCartaoCreditoId(),
                    l.getFaturaId(), l.getPagamentoFaturaId(), l.getDocumentoFiscalId(),
                    l.getValorRecebidoExibicao(), l.getSaldoRestante()
            );
        });

        service = new RecebimentoReceitaService(
                lancamentoRepository, contaRepository, recebimentoRepository,
                auditoriaRepository, recebimentoMapper, lancamentoMapper);
    }

    @Test
    void deveRegistrarRecebimentoParcialEQuitarComSegundoRecebimento() {
        Conta conta = criarConta(1L, "Nubank", new BigDecimal("500.00"), true);
        Lancamento receita = criarReceita(10L, new BigDecimal("1000.00"), conta);

        when(lancamentoRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(receita));
        when(contaRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(conta));

        RecebimentoReceitaOperacaoResponseDTO parcial = service.registrarRecebimento(
                10L,
                new RecebimentoReceitaRequestDTO(new BigDecimal("400.00"), 1L, LocalDate.of(2026, 3, 10), "Entrada", null)
        );

        assertEquals(new BigDecimal("1000.00"), parcial.valorPrevistoAnterior());
        assertEquals(new BigDecimal("1000.00"), parcial.valorPrevisto());
        assertEquals(0, parcial.valorExcedente().compareTo(BigDecimal.ZERO));
        assertEquals(new BigDecimal("400.00"), parcial.totalRecebido());
        assertEquals(new BigDecimal("600.00"), parcial.saldoRestante());
        assertEquals(StatusLancamento.PENDENTE, parcial.status());
        assertNull(parcial.dataEfetivacao());
        assertEquals(new BigDecimal("900.00"), conta.getSaldoAtual());

        RecebimentoReceitaOperacaoResponseDTO quitacao = service.registrarRecebimento(
                10L,
                new RecebimentoReceitaRequestDTO(new BigDecimal("600.00"), 1L, LocalDate.of(2026, 3, 20), "Quitação", false)
        );

        assertEquals(new BigDecimal("1000.00"), quitacao.valorPrevistoAnterior());
        assertEquals(new BigDecimal("1000.00"), quitacao.valorPrevisto());
        assertEquals(0, quitacao.valorExcedente().compareTo(BigDecimal.ZERO));
        assertEquals(new BigDecimal("1000.00"), quitacao.totalRecebido());
        assertEquals(0, quitacao.saldoRestante().compareTo(BigDecimal.ZERO));
        assertEquals(StatusLancamento.EFETIVADO, quitacao.status());
        assertEquals(LocalDate.of(2026, 3, 20), quitacao.dataEfetivacao());
        assertEquals(new BigDecimal("1500.00"), conta.getSaldoAtual());
        verify(auditoriaRepository, never()).save(any());
    }

    @Test
    void deveRejeitarExcedenteSemAutorizacaoInformandoSaldoEExcedente() {
        Conta conta = criarConta(1L, "Nubank", BigDecimal.ZERO, true);
        Lancamento receita = criarReceita(10L, new BigDecimal("1000.00"), conta);
        receita.setValorRecebido(new BigDecimal("300.00"));

        when(lancamentoRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(receita));
        when(contaRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(conta));

        RegraNegocioException exOmitido = assertThrows(RegraNegocioException.class, () -> service.registrarRecebimento(
                10L, new RecebimentoReceitaRequestDTO(new BigDecimal("720.00"), 1L, LocalDate.of(2026, 12, 7), null, null)));
        assertTrue(exOmitido.getMessage().contains("700.00"));
        assertTrue(exOmitido.getMessage().contains("20.00"));

        RegraNegocioException exFalse = assertThrows(RegraNegocioException.class, () -> service.registrarRecebimento(
                10L, new RecebimentoReceitaRequestDTO(new BigDecimal("720.00"), 1L, LocalDate.of(2026, 12, 7), null, false)));
        assertTrue(exFalse.getMessage().contains("700.00"));
        assertTrue(exFalse.getMessage().contains("20.00"));

        assertEquals(new BigDecimal("1000.00"), receita.getValor());
        assertEquals(new BigDecimal("300.00"), receita.getValorRecebido());
        assertEquals(StatusLancamento.PENDENTE, receita.getStatus());
        assertEquals(BigDecimal.ZERO, conta.getSaldoAtual());
        verify(recebimentoRepository, never()).save(any());
    }

    @Test
    void deveAceitarExcedenteAutorizadoAumentandoTotalEfetivandoERegistrandoAuditoria() {
        Conta conta = criarConta(7L, "Inter", new BigDecimal("300.00"), true);
        Lancamento receita = criarReceita(10L, new BigDecimal("1000.00"), conta);
        receita.setValorRecebido(new BigDecimal("300.00"));

        when(lancamentoRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(receita));
        when(contaRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(conta));

        RecebimentoReceitaOperacaoResponseDTO resposta = service.registrarRecebimento(
                10L,
                new RecebimentoReceitaRequestDTO(
                        new BigDecimal("720.00"), 7L, LocalDate.of(2026, 12, 7), "Recebimento com acréscimo", true)
        );

        assertEquals(new BigDecimal("1000.00"), resposta.valorPrevistoAnterior());
        assertEquals(new BigDecimal("1020.00"), resposta.valorPrevisto());
        assertEquals(new BigDecimal("20.00"), resposta.valorExcedente());
        assertEquals(new BigDecimal("1020.00"), resposta.totalRecebido());
        assertEquals(0, resposta.saldoRestante().compareTo(BigDecimal.ZERO));
        assertEquals(StatusLancamento.EFETIVADO, resposta.status());
        assertEquals(LocalDate.of(2026, 12, 7), resposta.dataEfetivacao());
        assertEquals(new BigDecimal("1020.00"), conta.getSaldoAtual());

        assertEquals(new BigDecimal("1000.00"), resposta.recebimento().valorPrevistoAnterior());
        assertEquals(new BigDecimal("1020.00"), resposta.recebimento().valorPrevistoPosterior());
        assertEquals(new BigDecimal("20.00"), resposta.recebimento().valorExcedente());

        ArgumentCaptor<RecebimentoReceitaAuditoria> captor = ArgumentCaptor.forClass(RecebimentoReceitaAuditoria.class);
        verify(auditoriaRepository).save(captor.capture());
        RecebimentoReceitaAuditoria aud = captor.getValue();
        assertEquals(TipoEventoAuditoriaRecebimento.AJUSTE_EXCEDENTE, aud.getTipoEvento());
        assertEquals(new BigDecimal("1000.00"), aud.getValorPrevistoAnterior());
        assertEquals(new BigDecimal("1020.00"), aud.getValorPrevistoPosterior());
        assertEquals(new BigDecimal("20.00"), aud.getValorExcedente());
    }

    @Test
    void deveRejeitarExcedenteAutorizadoQuandoNovoValorTotalUltrapassarLimiteMonetario() {
        Conta conta = criarConta(1L, "Nubank", BigDecimal.ZERO, true);
        Lancamento receita = criarReceita(10L, new BigDecimal("999999999999.90"), conta);
        receita.setValorRecebido(new BigDecimal("999999999999.00"));

        when(lancamentoRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(receita));
        when(contaRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(conta));

        assertThrows(RegraNegocioException.class, () -> service.registrarRecebimento(
                10L,
                new RecebimentoReceitaRequestDTO(new BigDecimal("1.00"), 1L, LocalDate.of(2026, 12, 7), null, true)
        ));

        assertEquals(new BigDecimal("999999999999.90"), receita.getValor());
        assertEquals(BigDecimal.ZERO, conta.getSaldoAtual());
        verify(recebimentoRepository, never()).save(any());
    }

    @Test
    void deveRejeitarValoresInvalidosELancamentosQueNaoSejamReceita() {
        Conta conta = criarConta(1L, "Nubank", BigDecimal.ZERO, true);
        Lancamento receita = criarReceita(10L, new BigDecimal("1000.00"), conta);
        receita.setValorRecebido(new BigDecimal("400.00"));

        when(lancamentoRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(receita));
        when(contaRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(conta));

        assertThrows(RegraNegocioException.class, () -> service.registrarRecebimento(
                10L, new RecebimentoReceitaRequestDTO(BigDecimal.ZERO, 1L, LocalDate.of(2026, 3, 10), null, false)));

        assertThrows(RegraNegocioException.class, () -> service.registrarRecebimento(
                10L, new RecebimentoReceitaRequestDTO(new BigDecimal("-50.00"), 1L, LocalDate.of(2026, 3, 10), null, false)));

        assertThrows(RegraNegocioException.class, () -> service.registrarRecebimento(
                10L, new RecebimentoReceitaRequestDTO(new BigDecimal("600.01"), 1L, LocalDate.of(2026, 3, 10), null, false)));

        assertThrows(RegraNegocioException.class, () -> service.registrarRecebimento(
                10L, new RecebimentoReceitaRequestDTO(new BigDecimal("0.999"), 1L, LocalDate.of(2026, 3, 10), null, true)));

        Lancamento despesa = criarReceita(11L, new BigDecimal("200.00"), conta);
        despesa.setTipo(TipoLancamento.DESPESA);
        when(lancamentoRepository.findByIdForUpdate(11L)).thenReturn(Optional.of(despesa));

        assertThrows(RegraNegocioException.class, () -> service.registrarRecebimento(
                11L, new RecebimentoReceitaRequestDTO(new BigDecimal("50.00"), 1L, LocalDate.of(2026, 3, 10), null, true)));

        assertEquals(BigDecimal.ZERO, conta.getSaldoAtual());
        verify(recebimentoRepository, never()).save(any());
    }

    @Test
    void deveRejeitarContaInativaEReceitaJaEfetivada() {
        Conta contaInativa = criarConta(2L, "Inativa", BigDecimal.ZERO, false);
        Lancamento receita = criarReceita(10L, new BigDecimal("500.00"), contaInativa);

        when(lancamentoRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(receita));
        when(contaRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(contaInativa));

        assertThrows(RegraNegocioException.class, () -> service.registrarRecebimento(
                10L, new RecebimentoReceitaRequestDTO(new BigDecimal("100.00"), 2L, LocalDate.of(2026, 3, 10), null, false)));

        Conta contaAtiva = criarConta(1L, "Ativa", BigDecimal.ZERO, true);
        receita.setStatus(StatusLancamento.EFETIVADO);
        when(contaRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(contaAtiva));

        assertThrows(RegraNegocioException.class, () -> service.registrarRecebimento(
                10L, new RecebimentoReceitaRequestDTO(new BigDecimal("100.00"), 1L, LocalDate.of(2026, 3, 10), null, true)));
    }

    @Test
    void deveEstornarRecebimentoComExcedenteDesfazendoAcrescimoERegistrandoAuditoria() {
        Conta conta = criarConta(7L, "Inter", new BigDecimal("1020.00"), true);
        Lancamento receita = criarReceita(10L, new BigDecimal("1020.00"), conta);
        receita.setValorRecebido(new BigDecimal("1020.00"));
        receita.setStatus(StatusLancamento.EFETIVADO);
        receita.setDataEfetivacao(LocalDate.of(2026, 12, 7));

        RecebimentoReceita recebimento = new RecebimentoReceita();
        recebimento.setId(50L);
        recebimento.setLancamento(receita);
        recebimento.setConta(conta);
        recebimento.setValor(new BigDecimal("720.00"));
        recebimento.setDataRecebimento(LocalDate.of(2026, 12, 7));
        recebimento.setValorPrevistoAnterior(new BigDecimal("1000.00"));
        recebimento.setValorPrevistoPosterior(new BigDecimal("1020.00"));
        recebimento.setValorExcedente(new BigDecimal("20.00"));

        when(lancamentoRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(receita));
        when(recebimentoRepository.findByIdAndLancamentoId(50L, 10L)).thenReturn(Optional.of(recebimento));
        when(contaRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(conta));

        LancamentoResponseDTO response = service.estornarRecebimento(10L, 50L);

        assertEquals(StatusLancamento.PENDENTE, response.status());
        assertNull(response.dataEfetivacao());
        assertEquals(new BigDecimal("1000.00"), response.valor());
        assertEquals(new BigDecimal("300.00"), response.valorRecebido());
        assertEquals(new BigDecimal("700.00"), response.saldoRestante());
        assertEquals(new BigDecimal("300.00"), conta.getSaldoAtual());
        verify(recebimentoRepository).delete(recebimento);

        ArgumentCaptor<RecebimentoReceitaAuditoria> captor = ArgumentCaptor.forClass(RecebimentoReceitaAuditoria.class);
        verify(auditoriaRepository).save(captor.capture());
        assertEquals(TipoEventoAuditoriaRecebimento.ESTORNO_AJUSTE_EXCEDENTE, captor.getValue().getTipoEvento());
        assertEquals(new BigDecimal("1020.00"), captor.getValue().getValorPrevistoAnterior());
        assertEquals(new BigDecimal("1000.00"), captor.getValue().getValorPrevistoPosterior());
        assertEquals(new BigDecimal("20.00"), captor.getValue().getValorExcedente());
    }

    @Test
    void deveLancar404QuandoRecebimentoNaoPertencerAReceita() {
        Conta conta = criarConta(1L, "Nubank", BigDecimal.ZERO, true);
        Lancamento receita = criarReceita(10L, new BigDecimal("1000.00"), conta);

        when(lancamentoRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(receita));
        when(recebimentoRepository.findByIdAndLancamentoId(999L, 10L)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.estornarRecebimento(10L, 999L));
    }

    private Conta criarConta(Long id, String nome, BigDecimal saldo, boolean ativo) {
        Conta c = new Conta();
        c.setId(id);
        c.setNome(nome);
        c.setSaldoInicial(saldo);
        c.setSaldoAtual(saldo);
        c.setAtivo(ativo);
        return c;
    }

    private Lancamento criarReceita(Long id, BigDecimal valor, Conta conta) {
        Categoria cat = new Categoria();
        cat.setId(1L);
        cat.setNome("Serviços");
        cat.setAtivo(true);

        Lancamento l = new Lancamento();
        l.setId(id);
        l.setTipo(TipoLancamento.RECEITA);
        l.setDescricao("Projeto consultoria");
        l.setValor(valor);
        l.setValorRecebido(BigDecimal.ZERO);
        l.setConta(conta);
        l.setCategoria(cat);
        l.setDataLancamento(LocalDate.of(2026, 3, 1));
        l.setDataVencimento(LocalDate.of(2026, 3, 15));
        l.setStatus(StatusLancamento.PENDENTE);
        return l;
    }
}
