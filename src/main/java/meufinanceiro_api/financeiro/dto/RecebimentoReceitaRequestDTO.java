package meufinanceiro_api.financeiro.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RecebimentoReceitaRequestDTO(
        @NotNull(message = "O valor do recebimento é obrigatório")
        @Positive(message = "O valor do recebimento deve ser maior que zero")
        @Digits(integer = 12, fraction = 2, message = "O valor do recebimento deve ter no máximo 12 dígitos inteiros e 2 decimais")
        @DecimalMax(value = "999999999999.99", message = "O valor do recebimento não pode ultrapassar R$ 999.999.999.999,99")
        BigDecimal valor,

        @NotNull(message = "A conta de destino é obrigatória")
        Long contaId,

        @NotNull(message = "A data do recebimento é obrigatória")
        LocalDate dataRecebimento,

        @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres")
        String observacoes,

        Boolean ajustarValorPrevisto
) {
}
