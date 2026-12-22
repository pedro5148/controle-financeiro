package meufinanceiro_api.faturamento.mapper;

import meufinanceiro_api.faturamento.domain.PagamentoFatura;
import meufinanceiro_api.faturamento.dto.PagamentoFaturaResponseDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface PagamentoFaturaMapper {

    @Mapping(target = "faturaId", source = "entity.fatura.id")
    @Mapping(target = "faturaMesAno", source = "entity.fatura.mesAno")
    @Mapping(target = "contaId", source = "entity.contaId")
    @Mapping(target = "contaNome", source = "contaNome")
    PagamentoFaturaResponseDTO toResponseDTO(PagamentoFatura entity, String contaNome);
}
