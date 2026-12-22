package meufinanceiro_api.faturamento.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PagamentoFaturaRequestDTO(
        @Positive(message = "O valor do pagamento deve ser maior que zero")
        @Digits(integer = 17, fraction = 2, message = "O valor do pagamento deve ter no máximo 17 dígitos inteiros e 2 casas decimais")
        BigDecimal valor,

        Long contaId,

        LocalDate dataPagamento,

        @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres")
        String observacoes
) {
    public PagamentoFaturaRequestDTO {
        observacoes = (observacoes == null || observacoes.isBlank()) ? null : observacoes.trim();
    }
}
