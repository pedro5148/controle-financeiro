package meufinanceiro_api.faturamento.service;

import meufinanceiro_api.faturamento.domain.CartaoCredito;
import meufinanceiro_api.faturamento.domain.Fatura;
import meufinanceiro_api.faturamento.dto.CartaoCreditoRequestDTO;
import meufinanceiro_api.faturamento.enums.StatusFatura;
import meufinanceiro_api.faturamento.mapper.CartaoCreditoMapper;
import meufinanceiro_api.faturamento.repository.CartaoCreditoRepository;
import meufinanceiro_api.faturamento.repository.FaturaRepository;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.service.FinanceiroFaturamentoService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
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

    @Test
    void deveRecalcularApenasFaturasAbertasESincronizarVencimentoDosLancamentosAoAlterarDatasDoCartao() {
        CartaoCredito cartao = new CartaoCredito();
        cartao.setId(10L);
        cartao.setNome("Nubank");
        cartao.setLimiteTotal(new BigDecimal("5000.00"));
        cartao.setDiaFechamento(5);
        cartao.setDiaVencimento(12);
        cartao.setContaPadraoId(1L);
        cartao.setPrincipal(true);
        cartao.setAtivo(true);

        Fatura faturaAberta = new Fatura();
        faturaAberta.setId(101L);
        faturaAberta.setCartao(cartao);
        faturaAberta.setMesAno("02/2027");
        faturaAberta.setStatus(StatusFatura.ABERTA);
        faturaAberta.setDataFechamento(LocalDate.of(2027, 2, 5));
        faturaAberta.setDataVencimento(LocalDate.of(2027, 2, 12));

        when(cartaoCreditoRepository.existsByNomeIgnoreCaseAndIdNot("Nubank", 10L)).thenReturn(false);
        when(cartaoCreditoRepository.findById(10L)).thenReturn(Optional.of(cartao));
        when(cartaoCreditoRepository.save(any(CartaoCredito.class))).thenAnswer(inv -> inv.getArgument(0));
        when(faturaRepository.findAllByCartaoIdAndStatus(10L, StatusFatura.ABERTA)).thenReturn(List.of(faturaAberta));
        when(faturaRepository.somarLimiteUtilizadoPorCartao(10L)).thenReturn(BigDecimal.ZERO);

        doAnswer(inv -> {
            CartaoCreditoRequestDTO req = inv.getArgument(0);
            CartaoCredito entity = inv.getArgument(1);
            entity.setNome(req.nome());
            entity.setLimiteTotal(req.limiteTotal());
            entity.setDiaFechamento(req.diaFechamento());
            entity.setDiaVencimento(req.diaVencimento());
            entity.setContaPadraoId(req.contaPadraoId());
            entity.setBandeira(req.bandeira());
            return null;
        }).when(cartaoCreditoMapper).atualizarEntidade(any(CartaoCreditoRequestDTO.class), any(CartaoCredito.class));

        CartaoCreditoRequestDTO dto = new CartaoCreditoRequestDTO(
                "Nubank",
                new BigDecimal("5000.00"),
                25,
                5,
                1L,
                "Mastercard",
                true,
                true
        );

        service.atualizar(10L, dto);

        assertEquals(LocalDate.of(2027, 1, 25), faturaAberta.getDataFechamento());
        assertEquals(LocalDate.of(2027, 2, 5), faturaAberta.getDataVencimento());
        verify(faturaRepository).findAllByCartaoIdAndStatus(10L, StatusFatura.ABERTA);
        verify(faturaRepository).saveAll(List.of(faturaAberta));
        verify(financeiroFaturamentoService).atualizarDataVencimentoLancamentosDaFatura(101L, LocalDate.of(2027, 2, 5));
    }
}
