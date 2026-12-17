package meufinanceiro_api.financeiro.service;

import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.dto.CategoriaRequestDTO;
import meufinanceiro_api.financeiro.dto.CategoriaResponseDTO;
import meufinanceiro_api.financeiro.dto.CategoriaUpdateDTO;
import meufinanceiro_api.financeiro.mapper.CategoriaMapper;
import meufinanceiro_api.financeiro.repository.CategoriaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CategoriaServiceTest {

    private CategoriaRepository categoriaRepository;
    private LancamentoRepository lancamentoRepository;
    private CategoriaMapper categoriaMapper;
    private CategoriaService service;

    @BeforeEach
    void setUp() {
        categoriaRepository = mock(CategoriaRepository.class);
        lancamentoRepository = mock(LancamentoRepository.class);
        categoriaMapper = Mappers.getMapper(CategoriaMapper.class);
        service = new CategoriaService(categoriaRepository, lancamentoRepository, categoriaMapper);

        when(categoriaRepository.save(any(Categoria.class))).thenAnswer(inv -> {
            Categoria c = inv.getArgument(0);
            if (c.getId() == null) {
                c.setId(1L);
            }
            return c;
        });
    }

    @Test
    void deveCriarCategoriaComProjecaoRendaDesmarcadaPorPadrao() {
        when(categoriaRepository.existsByNomeIgnoreCase("13º Salário")).thenReturn(false);

        CategoriaResponseDTO resposta = service.criar(new CategoriaRequestDTO("13º Salário", null, null));

        assertEquals(1L, resposta.id());
        assertEquals("13º Salário", resposta.nome());
        assertTrue(resposta.ativo());
        assertFalse(resposta.incluirNaProjecaoRenda());
    }

    @Test
    void deveCriarCategoriaComProjecaoRendaMarcadaQuandoInformadoTrue() {
        when(categoriaRepository.existsByNomeIgnoreCase("Salário")).thenReturn(false);

        CategoriaResponseDTO resposta = service.criar(new CategoriaRequestDTO("Salário", null, true));

        assertTrue(resposta.incluirNaProjecaoRenda());
    }

    @Test
    void devePreservarProjecaoRendaNaEdicaoQuandoCampoOmitido() {
        Categoria existente = criarCategoria(10L, "13º Salário", true);
        when(categoriaRepository.findWithSubcategoriasById(10L)).thenReturn(Optional.of(existente));
        when(categoriaRepository.existsByNomeIgnoreCaseAndIdNot("Décimo Terceiro", 10L)).thenReturn(false);

        CategoriaResponseDTO resposta = service.atualizar(10L, new CategoriaUpdateDTO("Décimo Terceiro", null));

        assertEquals("Décimo Terceiro", resposta.nome());
        assertTrue(resposta.incluirNaProjecaoRenda());
        assertTrue(existente.isIncluirNaProjecaoRenda());
    }

    @Test
    void devePermitirMarcarEDesmarcarProjecaoRendaNaEdicao() {
        Categoria existente = criarCategoria(10L, "13º Salário", false);
        when(categoriaRepository.findWithSubcategoriasById(10L)).thenReturn(Optional.of(existente));
        when(categoriaRepository.existsByNomeIgnoreCaseAndIdNot("13º Salário", 10L)).thenReturn(false);

        CategoriaResponseDTO marcada = service.atualizar(10L, new CategoriaUpdateDTO("13º Salário", true));
        assertTrue(marcada.incluirNaProjecaoRenda());
        assertTrue(existente.isIncluirNaProjecaoRenda());

        CategoriaResponseDTO desmarcada = service.atualizar(10L, new CategoriaUpdateDTO("13º Salário", false));
        assertFalse(desmarcada.incluirNaProjecaoRenda());
        assertFalse(existente.isIncluirNaProjecaoRenda());
    }

    @Test
    void deveRetornarProjecaoRendaNaListagemENaConsultaPorId() {
        Categoria salario = criarCategoria(1L, "Salário", true);
        Categoria bonus = criarCategoria(2L, "Bônus", false);

        when(categoriaRepository.findAllByOrderByNomeAsc()).thenReturn(List.of(bonus, salario));
        when(categoriaRepository.findWithSubcategoriasById(1L)).thenReturn(Optional.of(salario));

        List<CategoriaResponseDTO> lista = service.listarTodasCategorias(null);
        assertEquals(2, lista.size());
        assertFalse(lista.get(0).incluirNaProjecaoRenda());
        assertTrue(lista.get(1).incluirNaProjecaoRenda());

        CategoriaResponseDTO consulta = service.buscarPorId(1L);
        assertTrue(consulta.incluirNaProjecaoRenda());
    }

    private Categoria criarCategoria(Long id, String nome, boolean incluirNaProjecaoRenda) {
        Categoria categoria = new Categoria();
        categoria.setId(id);
        categoria.setNome(nome);
        categoria.setAtivo(true);
        categoria.setIncluirNaProjecaoRenda(incluirNaProjecaoRenda);
        return categoria;
    }
}
