package meufinanceiro_api.financeiro.dto;

import meufinanceiro_api.financeiro.enums.StatusLancamento;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RecebimentoReceitaOperacaoResponseDTO(
        RecebimentoReceitaResponseDTO recebimento,
        Long lancamentoId,
        BigDecimal valorPrevistoAnterior,
        BigDecimal valorPrevisto,
        BigDecimal valorExcedente,
        BigDecimal totalRecebido,
        BigDecimal saldoRestante,
        StatusLancamento status,
        LocalDate dataEfetivacao
) {
}
