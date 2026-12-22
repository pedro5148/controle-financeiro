package meufinanceiro_api.faturamento.service;

import meufinanceiro_api.faturamento.domain.CartaoCredito;
import meufinanceiro_api.faturamento.dto.CartaoCreditoRequestDTO;
import meufinanceiro_api.faturamento.mapper.CartaoCreditoMapper;
import meufinanceiro_api.faturamento.repository.CartaoCreditoRepository;
import meufinanceiro_api.faturamento.repository.FaturaRepository;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.service.FinanceiroFaturamentoService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CartaoCreditoServiceTest {

    private final CartaoCreditoRepository cartaoCreditoRepository = mock(CartaoCreditoRepository.class);
    private final FaturaRepository faturaRepository = mock(FaturaRepository.class);
    private final FinanceiroFaturamentoService financeiroFaturamentoService = mock(FinanceiroFaturamentoService.class);
    private final CartaoCreditoMapper cartaoCreditoMapper = mock(CartaoCreditoMapper.class);

    private final CartaoCreditoService service = new CartaoCreditoService(
            cartaoCreditoRepository,
            faturaRepository,
            financeiroFaturamentoService,
            cartaoCreditoMapper
    );

    @Test
    void naoDevePermitirPromoverCartaoInativoParaPrincipalQuandoAtivoForOmitido() {
        CartaoCredito cartaoInativo = new CartaoCredito();
        cartaoInativo.setId(2L);
        cartaoInativo.setNome("Cartão Antigo");
        cartaoInativo.setLimiteTotal(new BigDecimal("1000.00"));
        cartaoInativo.setDiaFechamento(5);
        cartaoInativo.setDiaVencimento(12);
        cartaoInativo.setContaPadraoId(1L);
        cartaoInativo.setPrincipal(false);
        cartaoInativo.setAtivo(false);

        when(cartaoCreditoRepository.existsByNomeIgnoreCaseAndIdNot("Cartão Antigo", 2L)).thenReturn(false);
        when(cartaoCreditoRepository.findById(2L)).thenReturn(Optional.of(cartaoInativo));

        CartaoCreditoRequestDTO dto = new CartaoCreditoRequestDTO(
                "Cartão Antigo",
                new BigDecimal("1000.00"),
                5,
                12,
                1L,
                "Visa",
                true,
                null
        );

        assertThrows(RegraNegocioException.class, () -> service.atualizar(2L, dto));
        verify(cartaoCreditoRepository, never()).removerFlagPrincipalDeOutrosCartoes(any());
        verify(cartaoCreditoRepository, never()).save(any());
    }
}
