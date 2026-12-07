package meufinanceiro_api.financeiro.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RecorrenciaDespesaResponseDTO(
        Long id,
        String descricao,
        BigDecimal valorMensal,
        ContaResponseDTO conta,
        CategoriaResponseDTO categoria,
        SubcategoriaResponseDTO subcategoria,
        String observacoes,
        LocalDate primeiroVencimento,
        Integer diaVencimento,
        boolean ativo,
        String competenciaEncerramento
) {
}
