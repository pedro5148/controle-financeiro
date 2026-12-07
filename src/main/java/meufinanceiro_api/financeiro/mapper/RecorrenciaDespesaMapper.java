package meufinanceiro_api.financeiro.mapper;

import meufinanceiro_api.financeiro.domain.RecorrenciaDespesa;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaResponseDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring", uses = {
        ContaMapper.class,
        CategoriaMapper.class,
        SubcategoriaMapper.class
})
public interface RecorrenciaDespesaMapper {

    @Mapping(target = "categoria", qualifiedByName = "semSubcategorias")
    RecorrenciaDespesaResponseDTO toResponseDTO(RecorrenciaDespesa entity);
}
