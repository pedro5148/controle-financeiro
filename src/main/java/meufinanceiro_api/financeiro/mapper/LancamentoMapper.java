package meufinanceiro_api.financeiro.mapper;

import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.dto.LancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoResponseDTO;
import meufinanceiro_api.financeiro.dto.LancamentoUpdateDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring", uses = {
        ContaMapper.class,
        CategoriaMapper.class,
        SubcategoriaMapper.class
})
public interface LancamentoMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "conta", ignore = true)
    @Mapping(target = "contaDestino", ignore = true)
    @Mapping(target = "categoria", ignore = true)
    @Mapping(target = "subcategoria", ignore = true)
    @Mapping(target = "parcelaAtual", ignore = true)
    @Mapping(target = "totalParcelas", ignore = true)
    @Mapping(target = "grupoParcelamentoId", ignore = true)
    @Mapping(target = "recorrenciaId", ignore = true)
    @Mapping(target = "competenciaMensal", ignore = true)
    @Mapping(target = "faturaId", ignore = true)
    @Mapping(target = "pagamentoFaturaId", ignore = true)
    @Mapping(target = "valorRecebido", ignore = true)
    @Mapping(target = "versao", ignore = true)
    Lancamento toEntity(LancamentoRequestDTO dto);

    @Mapping(target = "categoria", qualifiedByName = "semSubcategorias")
    @Mapping(target = "valorRecebido", expression = "java(entity.getValorRecebidoExibicao())")
    @Mapping(target = "saldoRestante", expression = "java(entity.getSaldoRestante())")
    LancamentoResponseDTO toResponseDTO(Lancamento entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "conta", ignore = true)
    @Mapping(target = "contaDestino", ignore = true)
    @Mapping(target = "categoria", ignore = true)
    @Mapping(target = "subcategoria", ignore = true)
    @Mapping(target = "tipoRecorrencia", ignore = true)
    @Mapping(target = "parcelaAtual", ignore = true)
    @Mapping(target = "totalParcelas", ignore = true)
    @Mapping(target = "grupoParcelamentoId", ignore = true)
    @Mapping(target = "recorrenciaId", ignore = true)
    @Mapping(target = "competenciaMensal", ignore = true)
    @Mapping(target = "faturaId", ignore = true)
    @Mapping(target = "pagamentoFaturaId", ignore = true)
    @Mapping(target = "valorRecebido", ignore = true)
    @Mapping(target = "versao", ignore = true)
    void atualizarEntidade(LancamentoUpdateDTO dto, @MappingTarget Lancamento entidade);
}
