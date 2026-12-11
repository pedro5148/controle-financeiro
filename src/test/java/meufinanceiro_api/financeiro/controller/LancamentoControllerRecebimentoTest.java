package meufinanceiro_api.financeiro.controller;

import meufinanceiro_api.financeiro.dto.LancamentoResponseDTO;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaOperacaoResponseDTO;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaResponseDTO;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.enums.TipoRecorrencia;
import meufinanceiro_api.financeiro.exception.GlobalExceptionHandler;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.service.LancamentoService;
import meufinanceiro_api.financeiro.service.RecebimentoReceitaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LancamentoControllerRecebimentoTest {

    private RecebimentoReceitaService recebimentoService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        LancamentoService lancamentoService = mock(LancamentoService.class);
        recebimentoService = mock(RecebimentoReceitaService.class);
        LancamentoController controller = new LancamentoController(lancamentoService, recebimentoService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void deveRegistrarRecebimentoRetornando201ComTotalAnteriorAtualizadoEExcedente() throws Exception {
        RecebimentoReceitaResponseDTO item = new RecebimentoReceitaResponseDTO(
                100L, 10L, 7L, "Inter", new BigDecimal("720.00"), LocalDate.of(2026, 12, 7),
                "Recebimento com acréscimo", new BigDecimal("1000.00"), new BigDecimal("1020.00"), new BigDecimal("20.00"));
        RecebimentoReceitaOperacaoResponseDTO response = new RecebimentoReceitaOperacaoResponseDTO(
                item, 10L, new BigDecimal("1000.00"), new BigDecimal("1020.00"), new BigDecimal("20.00"),
                new BigDecimal("1020.00"), BigDecimal.ZERO, StatusLancamento.EFETIVADO, LocalDate.of(2026, 12, 7));

        when(recebimentoService.registrarRecebimento(eq(10L), any())).thenReturn(response);

        mockMvc.perform(post("/api/lancamentos/10/recebimentos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "valor": 720.00,
                                  "contaId": 7,
                                  "dataRecebimento": "2026-12-07",
                                  "observacoes": "Recebimento com acréscimo",
                                  "ajustarValorPrevisto": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lancamentoId").value(10))
                .andExpect(jsonPath("$.valorPrevistoAnterior").value(1000.00))
                .andExpect(jsonPath("$.valorPrevisto").value(1020.00))
                .andExpect(jsonPath("$.valorExcedente").value(20.00))
                .andExpect(jsonPath("$.totalRecebido").value(1020.00))
                .andExpect(jsonPath("$.saldoRestante").value(0))
                .andExpect(jsonPath("$.status").value("EFETIVADO"))
                .andExpect(jsonPath("$.recebimento.id").value(100))
                .andExpect(jsonPath("$.recebimento.valorExcedente").value(20.00));
    }

    @Test
    void deveRejeitarPayloadInvalidoCom400() throws Exception {
        mockMvc.perform(post("/api/lancamentos/10/recebimentos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "valor": 0,
                                  "contaId": 1,
                                  "dataRecebimento": "2026-03-10"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validacoes.valor").exists());

        mockMvc.perform(post("/api/lancamentos/10/recebimentos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "valor": -10
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validacoes.valor").exists())
                .andExpect(jsonPath("$.validacoes.contaId").exists())
                .andExpect(jsonPath("$.validacoes.dataRecebimento").exists());

        mockMvc.perform(post("/api/lancamentos/10/recebimentos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "valor": 0.999,
                                  "contaId": 1,
                                  "dataRecebimento": "2026-03-10"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validacoes.valor").exists());

        verify(recebimentoService, never()).registrarRecebimento(any(), any());
    }

    @Test
    void deveListarEEstornarRecebimentos() throws Exception {
        when(recebimentoService.listarRecebimentos(10L)).thenReturn(List.of(
                new RecebimentoReceitaResponseDTO(
                        100L, 10L, 1L, "Nubank", new BigDecimal("400.00"), LocalDate.of(2026, 3, 10),
                        null, new BigDecimal("1000.00"), new BigDecimal("1000.00"), BigDecimal.ZERO)
        ));

        mockMvc.perform(get("/api/lancamentos/10/recebimentos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(100))
                .andExpect(jsonPath("$[0].valor").value(400.00))
                .andExpect(jsonPath("$[0].valorExcedente").value(0));

        LancamentoResponseDTO estornado = new LancamentoResponseDTO(
                10L, TipoLancamento.RECEITA, "Consultoria", new BigDecimal("1000.00"),
                null, null, null, null, null, null, null,
                LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 15), null,
                StatusLancamento.PENDENTE, null, TipoRecorrencia.NENHUMA,
                1, 1, null, null, null, null, null, null, null,
                BigDecimal.ZERO, new BigDecimal("1000.00"));
        when(recebimentoService.estornarRecebimento(10L, 100L)).thenReturn(estornado);

        mockMvc.perform(delete("/api/lancamentos/10/recebimentos/100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDENTE"))
                .andExpect(jsonPath("$.valorRecebido").value(0))
                .andExpect(jsonPath("$.saldoRestante").value(1000.00));
    }

    @Test
    void deveRetornar400QuandoSaldoRestanteExcedidoSemAutorizacao() throws Exception {
        when(recebimentoService.registrarRecebimento(eq(10L), any()))
                .thenThrow(new RegraNegocioException(
                        "O valor do recebimento (R$ 720.00) excede o saldo restante da receita (R$ 700.00) em R$ 20.00."));

        mockMvc.perform(post("/api/lancamentos/10/recebimentos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "valor": 720.00,
                                  "contaId": 1,
                                  "dataRecebimento": "2026-12-07"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.titulo").value("Regra de Negócio"));
    }
}
