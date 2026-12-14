package meufinanceiro_api.financeiro.dto;

import meufinanceiro_api.financeiro.enums.TipoLancamento;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RecorrenciaResponseDTO(
        Long id,
        TipoLancamento tipo,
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
