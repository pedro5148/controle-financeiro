package meufinanceiro_api.financeiro.mapper;

import meufinanceiro_api.financeiro.domain.RecebimentoReceita;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaResponseDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface RecebimentoReceitaMapper {

    @Mapping(target = "lancamentoId", source = "lancamento.id")
    @Mapping(target = "contaId", source = "conta.id")
    @Mapping(target = "contaNome", source = "conta.nome")
    RecebimentoReceitaResponseDTO toResponseDTO(RecebimentoReceita entity);
}
