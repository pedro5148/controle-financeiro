package meufinanceiro_api.financeiro.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record RecorrenciaDespesaUpdateDTO(

        @NotBlank(message = "A competência de início é obrigatória")
        @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$", message = "A competência de início deve estar no formato YYYY-MM")
        String competenciaInicio,

        @NotBlank(message = "A descrição é obrigatória")
        @Size(min = 2, max = 100, message = "A descrição deve ter entre 2 e 100 caracteres")
        String descricao,

        @NotNull(message = "O valor mensal é obrigatório")
        @Positive(message = "O valor mensal deve ser maior que zero")
        @Digits(integer = 17, fraction = 2, message = "O valor mensal deve ter no máximo 17 dígitos inteiros e 2 decimais")
        BigDecimal valorMensal,

        @NotNull(message = "A conta é obrigatória")
        Long contaId,

        @NotNull(message = "A categoria é obrigatória")
        Long categoriaId,

        Long subcategoriaId,

        String observacoes,

        @NotNull(message = "O dia de vencimento é obrigatório")
        @Min(value = 1, message = "O dia de vencimento deve estar entre 1 e 31")
        @Max(value = 31, message = "O dia de vencimento deve estar entre 1 e 31")
        Integer diaVencimento
) {
    public RecorrenciaDespesaUpdateDTO {
        competenciaInicio = (competenciaInicio != null) ? competenciaInicio.trim() : null;
        descricao = (descricao != null) ? descricao.trim().replaceAll("\\s+", " ") : null;
        observacoes = (observacoes == null || observacoes.isBlank())
                ? null
                : observacoes.trim();
    }
}
