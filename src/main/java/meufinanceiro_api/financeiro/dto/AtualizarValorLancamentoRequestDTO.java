package meufinanceiro_api.financeiro.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record AtualizarValorLancamentoRequestDTO(
        @NotNull(message = "O valor é obrigatório")
        @Positive(message = "O valor deve ser maior que zero")
        @Digits(integer = 12, fraction = 2, message = "O valor deve ter no máximo 12 dígitos inteiros e 2 decimais")
        @DecimalMax(value = "999999999999.99", message = "O valor não pode ultrapassar R$ 999.999.999.999,99")
        BigDecimal valor
) {
}
