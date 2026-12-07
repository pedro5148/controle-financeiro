package meufinanceiro_api.financeiro.controller;

import jakarta.persistence.EntityNotFoundException;
import meufinanceiro_api.financeiro.dto.CategoriaResponseDTO;
import meufinanceiro_api.financeiro.dto.ContaResponseDTO;
import meufinanceiro_api.financeiro.dto.EncerrarRecorrenciaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaResponseDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaUpdateDTO;
import meufinanceiro_api.financeiro.dto.SubcategoriaResponseDTO;
import meufinanceiro_api.financeiro.exception.GlobalExceptionHandler;
import meufinanceiro_api.financeiro.service.RecorrenciaDespesaService;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RecorrenciaDespesaControllerTest {

    private RecorrenciaDespesaService recorrenciaDespesaService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        recorrenciaDespesaService = mock(RecorrenciaDespesaService.class);
        RecorrenciaDespesaController controller = new RecorrenciaDespesaController(recorrenciaDespesaService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void deveCadastrarEConsultarRecorrencia() throws Exception {
        RecorrenciaDespesaResponseDTO response = criarResponse(1L, true, null);
        when(recorrenciaDespesaService.criar(any(RecorrenciaDespesaRequestDTO.class))).thenReturn(response);
        when(recorrenciaDespesaService.buscarPorId(1L)).thenReturn(response);
        when(recorrenciaDespesaService.listar(true)).thenReturn(List.of(response));

        mockMvc.perform(post("/api/recorrencias")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "descricao": "Aluguel",
                                  "valorMensal": 1500.00,
                                  "contaId": 1,
                                  "categoriaId": 10,
                                  "subcategoriaId": 20,
                                  "observacoes": "Vence todo dia 10",
                                  "primeiroVencimento": "2026-01-10",
                                  "diaVencimento": 10,
                                  "primeiroLancamentoEfetivado": false
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.descricao").value("Aluguel"))
                .andExpect(jsonPath("$.valorMensal").value(1500.00))
                .andExpect(jsonPath("$.diaVencimento").value(10))
                .andExpect(jsonPath("$.ativo").value(true));

        mockMvc.perform(get("/api/recorrencias/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.conta.id").value(1))
                .andExpect(jsonPath("$.categoria.id").value(10))
                .andExpect(jsonPath("$.subcategoria.id").value(20));

        mockMvc.perform(get("/api/recorrencias").param("ativo", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));
    }

    @Test
    void deveEditarAPartirDeCompetenciaEEncerrarRecorrencia() throws Exception {
        RecorrenciaDespesaResponseDTO atualizada = new RecorrenciaDespesaResponseDTO(
                1L,
                "Aluguel Reajustado",
                new BigDecimal("1700.00"),
                new ContaResponseDTO(1L, "Nubank", BigDecimal.ZERO, BigDecimal.ZERO, LocalDate.of(2026, 1, 1), true, true),
                new CategoriaResponseDTO(10L, "Moradia", true, null),
                new SubcategoriaResponseDTO(20L, "Aluguel", true),
                "Novo valor",
                LocalDate.of(2026, 1, 10),
                15,
                true,
                null
        );
        RecorrenciaDespesaResponseDTO encerrada = criarResponse(1L, false, "2026-06");

        when(recorrenciaDespesaService.atualizarAPartirDeCompetencia(eq(1L), any(RecorrenciaDespesaUpdateDTO.class)))
                .thenReturn(atualizada);
        when(recorrenciaDespesaService.encerrar(eq(1L), any(EncerrarRecorrenciaRequestDTO.class)))
                .thenReturn(encerrada);

        mockMvc.perform(put("/api/recorrencias/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "competenciaInicio": "2026-04",
                                  "descricao": "Aluguel Reajustado",
                                  "valorMensal": 1700.00,
                                  "contaId": 1,
                                  "categoriaId": 10,
                                  "subcategoriaId": 20,
                                  "observacoes": "Novo valor",
                                  "diaVencimento": 15
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.descricao").value("Aluguel Reajustado"))
                .andExpect(jsonPath("$.valorMensal").value(1700.00))
                .andExpect(jsonPath("$.diaVencimento").value(15));

        mockMvc.perform(patch("/api/recorrencias/1/encerrar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "competenciaInicio": "2026-06",
                                  "cancelarPendentes": true
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ativo").value(false))
                .andExpect(jsonPath("$.competenciaEncerramento").value("2026-06"));
    }

    @Test
    void deveRetornar400ParaPayloadInvalidoE404QuandoNaoEncontrada() throws Exception {
        mockMvc.perform(patch("/api/recorrencias/1/encerrar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "competenciaInicio": "2026-13"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validacoes.competenciaInicio").exists());

        when(recorrenciaDespesaService.buscarPorId(999L))
                .thenThrow(new EntityNotFoundException("Recorrência de despesa não encontrada."));

        mockMvc.perform(get("/api/recorrencias/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    private RecorrenciaDespesaResponseDTO criarResponse(Long id, boolean ativo, String competenciaEncerramento) {
        return new RecorrenciaDespesaResponseDTO(
                id,
                "Aluguel",
                new BigDecimal("1500.00"),
                new ContaResponseDTO(1L, "Nubank", BigDecimal.ZERO, BigDecimal.ZERO, LocalDate.of(2026, 1, 1), true, true),
                new CategoriaResponseDTO(10L, "Moradia", true, null),
                new SubcategoriaResponseDTO(20L, "Aluguel", true),
                "Vence todo dia 10",
                LocalDate.of(2026, 1, 10),
                10,
                ativo,
                competenciaEncerramento
        );
    }
}
