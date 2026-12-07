package meufinanceiro_api.financeiro.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record EncerrarRecorrenciaRequestDTO(

        @NotBlank(message = "A competência de início é obrigatória")
        @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$", message = "A competência de início deve estar no formato YYYY-MM")
        String competenciaInicio,

        Boolean cancelarPendentes
) {
    public EncerrarRecorrenciaRequestDTO {
        competenciaInicio = (competenciaInicio != null) ? competenciaInicio.trim() : null;
    }
}
