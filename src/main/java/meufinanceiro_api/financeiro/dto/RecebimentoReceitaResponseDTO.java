package meufinanceiro_api.financeiro.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RecebimentoReceitaResponseDTO(
        Long id,
        Long lancamentoId,
        Long contaId,
        String contaNome,
        BigDecimal valor,
        LocalDate dataRecebimento,
        String observacoes,
        BigDecimal valorPrevistoAnterior,
        BigDecimal valorPrevistoPosterior,
        BigDecimal valorExcedente
) {
}
