package meufinanceiro_api.financeiro.controller;

import meufinanceiro_api.financeiro.dto.CategoriaRequestDTO;
import meufinanceiro_api.financeiro.dto.CategoriaResponseDTO;
import meufinanceiro_api.financeiro.dto.CategoriaUpdateDTO;
import meufinanceiro_api.financeiro.exception.GlobalExceptionHandler;
import meufinanceiro_api.financeiro.service.CategoriaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CategoriaControllerTest {

    private CategoriaService categoriaService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        categoriaService = mock(CategoriaService.class);
        CategoriaController controller = new CategoriaController(categoriaService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void deveCadastrarCategoriaComESemIncluirNaProjecaoRenda() throws Exception {
        when(categoriaService.criar(any(CategoriaRequestDTO.class)))
                .thenReturn(new CategoriaResponseDTO(1L, "13º Salário", true, true, List.of()))
                .thenReturn(new CategoriaResponseDTO(2L, "Freelance", true, false, List.of()));

        mockMvc.perform(post("/api/categorias")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "nome": "13º Salário",
                                  "incluirNaProjecaoRenda": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.nome").value("13º Salário"))
                .andExpect(jsonPath("$.incluirNaProjecaoRenda").value(true));

        mockMvc.perform(post("/api/categorias")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "nome": "Freelance"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(2))
                .andExpect(jsonPath("$.incluirNaProjecaoRenda").value(false));

        ArgumentCaptor<CategoriaRequestDTO> captor = ArgumentCaptor.forClass(CategoriaRequestDTO.class);
        verify(categoriaService, times(2)).criar(captor.capture());
        assertEquals(Boolean.TRUE, captor.getAllValues().get(0).incluirNaProjecaoRenda());
        assertNull(captor.getAllValues().get(1).incluirNaProjecaoRenda());
    }

    @Test
    void deveEditarCategoriaComCampoOmitidoEComFalseExplicito() throws Exception {
        when(categoriaService.atualizar(eq(1L), any(CategoriaUpdateDTO.class)))
                .thenReturn(new CategoriaResponseDTO(1L, "13º Salário", true, true, List.of()))
                .thenReturn(new CategoriaResponseDTO(1L, "13º Salário", true, false, List.of()));

        mockMvc.perform(put("/api/categorias/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "nome": "13º Salário"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incluirNaProjecaoRenda").value(true));

        mockMvc.perform(put("/api/categorias/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "nome": "13º Salário",
                                  "incluirNaProjecaoRenda": false
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incluirNaProjecaoRenda").value(false));

        ArgumentCaptor<CategoriaUpdateDTO> captor = ArgumentCaptor.forClass(CategoriaUpdateDTO.class);
        verify(categoriaService, times(2)).atualizar(eq(1L), captor.capture());
        assertNull(captor.getAllValues().get(0).incluirNaProjecaoRenda());
        assertEquals(Boolean.FALSE, captor.getAllValues().get(1).incluirNaProjecaoRenda());
    }

    @Test
    void deveRetornarIncluirNaProjecaoRendaNaListagemENaConsultaPorId() throws Exception {
        CategoriaResponseDTO salario = new CategoriaResponseDTO(1L, "Salário", true, true, List.of());
        CategoriaResponseDTO outros = new CategoriaResponseDTO(2L, "Outros", true, false, List.of());

        when(categoriaService.listarTodasCategorias(null)).thenReturn(List.of(outros, salario));
        when(categoriaService.buscarPorId(1L)).thenReturn(salario);

        mockMvc.perform(get("/api/categorias"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].incluirNaProjecaoRenda").value(false))
                .andExpect(jsonPath("$[1].incluirNaProjecaoRenda").value(true));

        mockMvc.perform(get("/api/categorias/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incluirNaProjecaoRenda").value(true));
    }
}
