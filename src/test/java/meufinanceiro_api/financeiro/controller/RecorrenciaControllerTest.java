package meufinanceiro_api.financeiro.controller;

import jakarta.persistence.EntityNotFoundException;
import meufinanceiro_api.financeiro.dto.CategoriaResponseDTO;
import meufinanceiro_api.financeiro.dto.ContaResponseDTO;
import meufinanceiro_api.financeiro.dto.EncerrarRecorrenciaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaResponseDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaUpdateDTO;
import meufinanceiro_api.financeiro.dto.SubcategoriaResponseDTO;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.exception.GlobalExceptionHandler;
import meufinanceiro_api.financeiro.service.RecorrenciaService;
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

class RecorrenciaControllerTest {

    private RecorrenciaService recorrenciaService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        recorrenciaService = mock(RecorrenciaService.class);
        RecorrenciaController controller = new RecorrenciaController(recorrenciaService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void deveCadastrarEConsultarRecorrenciaDeDespesaEReceita() throws Exception {
        RecorrenciaResponseDTO responseDespesa = criarResponse(1L, TipoLancamento.DESPESA, "Aluguel", new BigDecimal("1500.00"), true, null);
        RecorrenciaResponseDTO responseReceita = criarResponse(2L, TipoLancamento.RECEITA, "Salário", new BigDecimal("8500.00"), true, null);

        when(recorrenciaService.criar(any(RecorrenciaRequestDTO.class)))
                .thenReturn(responseDespesa)
                .thenReturn(responseReceita);
        when(recorrenciaService.buscarPorId(1L)).thenReturn(responseDespesa);
        when(recorrenciaService.listar(true, null)).thenReturn(List.of(responseDespesa, responseReceita));
        when(recorrenciaService.listar(true, TipoLancamento.RECEITA)).thenReturn(List.of(responseReceita));

        // Compatibilidade: sem enviar campo `tipo`, assume DESPESA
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
                .andExpect(jsonPath("$.tipo").value("DESPESA"))
                .andExpect(jsonPath("$.descricao").value("Aluguel"))
                .andExpect(jsonPath("$.valorMensal").value(1500.00))
                .andExpect(jsonPath("$.diaVencimento").value(10))
                .andExpect(jsonPath("$.ativo").value(true));

        // Receita fixa mensal (Salário)
        mockMvc.perform(post("/api/recorrencias")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tipo": "RECEITA",
                                  "descricao": "Salário",
                                  "valorMensal": 8500.00,
                                  "contaId": 1,
                                  "categoriaId": 10,
                                  "subcategoriaId": 20,
                                  "observacoes": "Recebimento mensal",
                                  "primeiroVencimento": "2026-01-05",
                                  "diaVencimento": 5,
                                  "primeiroLancamentoEfetivado": true,
                                  "dataEfetivacaoInicial": "2026-01-05"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(2))
                .andExpect(jsonPath("$.tipo").value("RECEITA"))
                .andExpect(jsonPath("$.descricao").value("Salário"))
                .andExpect(jsonPath("$.valorMensal").value(8500.00));

        mockMvc.perform(get("/api/recorrencias/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.tipo").value("DESPESA"))
                .andExpect(jsonPath("$.conta.id").value(1))
                .andExpect(jsonPath("$.categoria.id").value(10))
                .andExpect(jsonPath("$.subcategoria.id").value(20));

        mockMvc.perform(get("/api/recorrencias").param("ativo", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(get("/api/recorrencias").param("ativo", "true").param("tipo", "RECEITA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(2))
                .andExpect(jsonPath("$[0].tipo").value("RECEITA"));
    }

    @Test
    void deveEditarAPartirDeCompetenciaEEncerrarRecorrencia() throws Exception {
        RecorrenciaResponseDTO atualizada = new RecorrenciaResponseDTO(
                1L,
                TipoLancamento.DESPESA,
                "Aluguel Reajustado",
                new BigDecimal("1700.00"),
                new ContaResponseDTO(1L, "Nubank", BigDecimal.ZERO, BigDecimal.ZERO, LocalDate.of(2026, 1, 1), true, true),
                new CategoriaResponseDTO(10L, "Moradia", true, false, null),
                new SubcategoriaResponseDTO(20L, "Aluguel", true),
                "Novo valor",
                LocalDate.of(2026, 1, 10),
                15,
                true,
                null
        );
        RecorrenciaResponseDTO encerrada = criarResponse(1L, TipoLancamento.DESPESA, "Aluguel", new BigDecimal("1500.00"), false, "2026-06");

        when(recorrenciaService.atualizarAPartirDeCompetencia(eq(1L), any(RecorrenciaUpdateDTO.class)))
                .thenReturn(atualizada);
        when(recorrenciaService.encerrar(eq(1L), any(EncerrarRecorrenciaRequestDTO.class)))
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

        when(recorrenciaService.buscarPorId(999L))
                .thenThrow(new EntityNotFoundException("Recorrência não encontrada."));

        mockMvc.perform(get("/api/recorrencias/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    private RecorrenciaResponseDTO criarResponse(
            Long id,
            TipoLancamento tipo,
            String descricao,
            BigDecimal valorMensal,
            boolean ativo,
            String competenciaEncerramento) {
        return new RecorrenciaResponseDTO(
                id,
                tipo,
                descricao,
                valorMensal,
                new ContaResponseDTO(1L, "Nubank", BigDecimal.ZERO, BigDecimal.ZERO, LocalDate.of(2026, 1, 1), true, true),
                new CategoriaResponseDTO(10L, "Moradia", true, false, null),
                new SubcategoriaResponseDTO(20L, "Aluguel", true),
                "Observação",
                LocalDate.of(2026, 1, 10),
                10,
                ativo,
                competenciaEncerramento
        );
    }
}
