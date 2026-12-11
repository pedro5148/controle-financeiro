package meufinanceiro_api.financeiro.controller;

import jakarta.persistence.EntityNotFoundException;
import meufinanceiro_api.financeiro.dto.AtualizarValorLancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoResponseDTO;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoAjusteLancamento;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LancamentoControllerAtualizarValorTest {

    private LancamentoService lancamentoService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        lancamentoService = mock(LancamentoService.class);
        LancamentoController controller = new LancamentoController(lancamentoService, mock(RecebimentoReceitaService.class));
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void deveRetornar200ComLancamentoAtualizado() throws Exception {
        LancamentoResponseDTO response = new LancamentoResponseDTO(
                10L,
                TipoLancamento.DESPESA,
                "Mercado",
                new BigDecimal("210.50"),
                new BigDecimal("220.50"),
                TipoAjusteLancamento.DESCONTO,
                new BigDecimal("10.00"),
                null,
                null,
                null,
                null,
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 10),
                null,
                StatusLancamento.PENDENTE,
                "Obs",
                TipoRecorrencia.NENHUMA,
                1,
                1,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );

        when(lancamentoService.atualizarValor(eq(10L), eq(new AtualizarValorLancamentoRequestDTO(new BigDecimal("210.50")))))
                .thenReturn(response);

        mockMvc.perform(patch("/api/lancamentos/10/valor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "valor": 210.50
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.valor").value(210.50))
                .andExpect(jsonPath("$.valorOriginal").value(220.50))
                .andExpect(jsonPath("$.tipoAjuste").value("DESCONTO"))
                .andExpect(jsonPath("$.valorAjuste").value(10.00));
    }

    @Test
    void deveRetornar400QuandoValorForInvalidoNaValidacaoDoDto() throws Exception {
        mockMvc.perform(patch("/api/lancamentos/10/valor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "valor": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.titulo").value("Erro de Validação"))
                .andExpect(jsonPath("$.validacoes.valor").exists());

        mockMvc.perform(patch("/api/lancamentos/10/valor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "valor": 10.123
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validacoes.valor").exists());

        mockMvc.perform(patch("/api/lancamentos/10/valor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validacoes.valor").exists());

        verify(lancamentoService, never()).atualizarValor(any(), any());
    }

    @Test
    void deveRetornar400QuandoRegraDeNegocioFalhar() throws Exception {
        when(lancamentoService.atualizarValor(eq(10L), any()))
                .thenThrow(new RegraNegocioException("Movimentações de pagamento de fatura não podem ser editadas diretamente."));

        mockMvc.perform(patch("/api/lancamentos/10/valor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "valor": 100.00
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.titulo").value("Regra de Negócio"));
    }

    @Test
    void deveRetornar404QuandoLancamentoNaoForEncontrado() throws Exception {
        when(lancamentoService.atualizarValor(eq(999L), any()))
                .thenThrow(new EntityNotFoundException("Lançamento não encontrado."));

        mockMvc.perform(patch("/api/lancamentos/999/valor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "valor": 100.00
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.titulo").value("Não Encontrado"));
    }
}
