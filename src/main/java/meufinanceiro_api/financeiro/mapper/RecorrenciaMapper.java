package meufinanceiro_api.financeiro.mapper;

import meufinanceiro_api.financeiro.domain.Recorrencia;
import meufinanceiro_api.financeiro.dto.RecorrenciaResponseDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring", uses = {
        ContaMapper.class,
        CategoriaMapper.class,
        SubcategoriaMapper.class
})
public interface RecorrenciaMapper {

    @Mapping(target = "categoria", qualifiedByName = "semSubcategorias")
    RecorrenciaResponseDTO toResponseDTO(Recorrencia entity);
}
