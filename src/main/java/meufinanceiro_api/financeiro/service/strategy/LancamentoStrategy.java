package meufinanceiro_api.financeiro.service.strategy;

import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.dto.LancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoResponseDTO;
import meufinanceiro_api.financeiro.dto.LancamentoUpdateDTO;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;

import java.math.BigDecimal;
import java.util.List;

public interface LancamentoStrategy {
    boolean isApplicable(LancamentoRequestDTO dto);
    boolean isApplicable(LancamentoUpdateDTO dto);
    boolean isApplicable(Lancamento lancamento);
    List<LancamentoResponseDTO> processar(LancamentoRequestDTO dto);
    LancamentoResponseDTO atualizar(Lancamento existente, LancamentoUpdateDTO dto, boolean atualizarPendentesDoGrupo);
    LancamentoResponseDTO atualizarValor(Lancamento existente, BigDecimal novoValor);
    void excluir(Lancamento lancamento, boolean excluirPendentesDoGrupo);

    default boolean suportaConversaoDe(Lancamento existente) {
        return false;
    }

    default LancamentoResponseDTO converter(Lancamento existente, LancamentoUpdateDTO dto, boolean atualizarPendentesDoGrupo) {
        throw new RegraNegocioException(
                "Não é permitido converter um lançamento de cartão de crédito para conta bancária. Exclua o lançamento e crie um novo.");
    }
}
