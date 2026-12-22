package meufinanceiro_api.financeiro.service.strategy;

import meufinanceiro_api.faturamento.domain.CartaoCredito;
import meufinanceiro_api.faturamento.domain.Fatura;
import meufinanceiro_api.faturamento.service.CartaoCreditoService;
import meufinanceiro_api.faturamento.service.FaturaService;
import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.domain.Subcategoria;
import meufinanceiro_api.financeiro.dto.LancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoResponseDTO;
import meufinanceiro_api.financeiro.dto.LancamentoUpdateDTO;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.enums.TipoRecorrencia;
import meufinanceiro_api.financeiro.enums.TipoValorParcelamento;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.mapper.LancamentoMapper;
import meufinanceiro_api.financeiro.repository.CategoriaRepository;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.SubcategoriaRepository;
import meufinanceiro_api.financeiro.service.LancamentoAjusteCalculator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class LancamentoCreditoStrategy extends AbstractLancamentoStrategy {

    private final CartaoCreditoService cartaoCreditoService;
    private final FaturaService faturaService;

    public LancamentoCreditoStrategy(
            LancamentoRepository repository,
            ContaRepository contaRepository,
            CategoriaRepository categoriaRepository,
            SubcategoriaRepository subcategoriaRepository,
            LancamentoMapper mapper,
            CartaoCreditoService cartaoCreditoService,
            FaturaService faturaService) {
        super(repository, contaRepository, categoriaRepository, subcategoriaRepository, mapper);
        this.cartaoCreditoService = cartaoCreditoService;
        this.faturaService = faturaService;
    }

    @Override
    public boolean isApplicable(LancamentoRequestDTO dto) {
        return dto.cartaoCreditoId() != null;
    }

    @Override
    public boolean isApplicable(LancamentoUpdateDTO dto) {
        return dto.cartaoCreditoId() != null;
    }

    @Override
    public boolean isApplicable(Lancamento lancamento) {
        return lancamento.getCartaoCreditoId() != null;
    }

    @Override
    public boolean suportaConversaoDe(Lancamento existente) {
        return existente != null && existente.getCartaoCreditoId() == null;
    }

    @Override
    @Transactional
    public LancamentoResponseDTO converter(Lancamento lancamentoExistente, LancamentoUpdateDTO dto, boolean atualizarPendentesDoGrupo) {
        if (lancamentoExistente.getTipo() != TipoLancamento.DESPESA) {
            throw new RegraNegocioException(
                    "Apenas lançamentos do tipo DESPESA podem ser convertidos para cartão de crédito.");
        }

        if (dto.tipo() != TipoLancamento.DESPESA) {
            throw new RegraNegocioException(
                    "Lançamentos no cartão de crédito devem ser exclusivamente do tipo DESPESA.");
        }

        if (lancamentoExistente.getTipoRecorrencia() == TipoRecorrencia.PARCELADO
                || lancamentoExistente.getGrupoParcelamentoId() != null) {
            throw new RegraNegocioException(
                    "Não é permitido converter despesas parceladas para cartão de crédito. Exclua o parcelamento e cadastre a compra parcelada diretamente no cartão.");
        }

        if (lancamentoExistente.getTipoRecorrencia() == TipoRecorrencia.FIXO_MENSAL
                || lancamentoExistente.getRecorrenciaId() != null) {
            throw new RegraNegocioException(
                    "Não é permitido converter despesas fixas mensais (recorrentes) para cartão de crédito, pois despesas recorrentes não são suportadas no cartão.");
        }

        if (dto.contaId() != null) {
            throw new RegraNegocioException(
                    "Lançamentos no cartão de crédito não devem informar conta bancária de origem ou destino.");
        }

        if (dto.contaDestinoId() != null) {
            throw new RegraNegocioException(
                    "A conta de destino só deve ser informada em lançamentos do tipo TRANSFERENCIA.");
        }

        if (dto.cartaoCreditoId() == null) {
            throw new RegraNegocioException(
                    "O cartão de crédito é obrigatório para conversão.");
        }

        if (dto.dataLancamento() == null) {
            throw new RegraNegocioException(
                    "A data de lançamento é obrigatória para conversão.");
        }

        BigDecimal valorFinal = LancamentoAjusteCalculator.validarValorParaConversaoCartao(
                dto.valor(),
                dto.valorOriginal(),
                dto.tipoAjuste(),
                dto.valorAjuste()
        );

        Categoria categoria = resolverCategoriaAtiva(dto.categoriaId());
        Subcategoria subcategoria = resolverSubcategoriaAtiva(dto.categoriaId(), dto.subcategoriaId());

        CartaoCredito cartao = cartaoCreditoService.obterCartaoAtivo(dto.cartaoCreditoId());
        cartaoCreditoService.validarLimiteDisponivel(cartao, valorFinal);

        Fatura faturaDestino = faturaService.obterOuCriarFaturaAbertaNaCompetenciaDaCompra(
                cartao,
                dto.dataLancamento()
        );

        StatusLancamento statusAnterior = lancamentoExistente.getStatus();
        BigDecimal valorAnterior = lancamentoExistente.getValor();
        Conta contaAnterior = lancamentoExistente.getConta();

        if (statusAnterior == StatusLancamento.EFETIVADO) {
            if (contaAnterior == null) {
                throw new RegraNegocioException(
                        "Despesa efetivada sem conta bancária vinculada para estorno.");
            }
            contaAnterior.creditar(valorAnterior);
            contaRepository.save(contaAnterior);
        }

        mapper.atualizarEntidade(dto, lancamentoExistente);
        lancamentoExistente.setTipo(TipoLancamento.DESPESA);
        lancamentoExistente.setValor(valorFinal);
        lancamentoExistente.setValorOriginal(null);
        lancamentoExistente.setTipoAjuste(null);
        lancamentoExistente.setValorAjuste(null);
        lancamentoExistente.setConta(null);
        lancamentoExistente.setContaDestino(null);
        lancamentoExistente.setCategoria(categoria);
        lancamentoExistente.setSubcategoria(subcategoria);
        lancamentoExistente.setCartaoCreditoId(cartao.getId());
        lancamentoExistente.setFaturaId(faturaDestino.getId());
        lancamentoExistente.setDataVencimento(faturaDestino.getDataVencimento());
        lancamentoExistente.setStatus(StatusLancamento.PENDENTE);
        lancamentoExistente.setDataEfetivacao(null);
        lancamentoExistente.setTipoRecorrencia(TipoRecorrencia.NENHUMA);
        lancamentoExistente.setParcelaAtual(1);
        lancamentoExistente.setTotalParcelas(1);
        lancamentoExistente.setGrupoParcelamentoId(null);

        Lancamento salvo = atualizarESalvarLancamento(lancamentoExistente);
        posProcessarAtualizacao(salvo, dto);

        return mapper.toResponseDTO(salvo);
    }

    @Override
    protected void preencherEntidadesEspecificas(Lancamento lancamento, LancamentoRequestDTO dto) {
        validarEPreencherRegrasCredito(lancamento, dto.cartaoCreditoId());
    }

    @Override
    @Transactional
    public LancamentoResponseDTO atualizar(Lancamento lancamentoExistente, LancamentoUpdateDTO dto, boolean atualizarPendentesDoGrupo) {
        Long cartaoCreditoIdOriginal = lancamentoExistente.getCartaoCreditoId();
        LocalDate dataLancamentoOriginal = lancamentoExistente.getDataLancamento();
        Long faturaIdOriginal = lancamentoExistente.getFaturaId();
        LocalDate dataVencimentoOriginal = lancamentoExistente.getDataVencimento();
        BigDecimal valorOriginal = lancamentoExistente.getValor();

        boolean recalcularFatura = deveRecalcularFatura(
                cartaoCreditoIdOriginal,
                dataLancamentoOriginal,
                faturaIdOriginal,
                dto
        );

        if (recalcularFatura) {
            // Fase 1: Estorno financeiro da fatura original antes da mutação
            reverterImpactoFinanceiro(lancamentoExistente);
        }

        // Fase 2: Mesclagem e validação dos novos dados (preservando metadados de parcelamento)
        mapper.atualizarEntidade(dto, lancamentoExistente);
        preencherEntidadesComunsAtualizacao(lancamentoExistente, dto);
        validarEPreencherRegrasCredito(lancamentoExistente, dto.cartaoCreditoId());

        CartaoCredito cartao = cartaoCreditoService.obterCartaoAtivo(lancamentoExistente.getCartaoCreditoId());

        Lancamento salvo;
        if (recalcularFatura) {
            cartaoCreditoService.validarLimiteDisponivel(cartao, lancamentoExistente.getValor());
            atribuirFaturaRecalculada(lancamentoExistente, cartao);
            salvo = atualizarESalvarLancamento(lancamentoExistente);
        } else {
            Fatura faturaOriginal = faturaService.buscarEntidadePorId(faturaIdOriginal);
            faturaOriginal.validarAbertaParaMovimentacao();

            lancamentoExistente.setFaturaId(faturaIdOriginal);
            lancamentoExistente.setDataVencimento(
                    dataVencimentoOriginal != null ? dataVencimentoOriginal : faturaOriginal.getDataVencimento()
            );

            BigDecimal diferencaValor = lancamentoExistente.getValor().subtract(valorOriginal);
            if (diferencaValor.compareTo(BigDecimal.ZERO) > 0) {
                cartaoCreditoService.validarLimiteDisponivel(cartao, diferencaValor);
            }

            ajustarValorFaturaPelaDiferenca(faturaIdOriginal, diferencaValor);
            salvo = repository.save(lancamentoExistente);
            repository.flush();
        }

        // Fase 4: Se solicitado e fizer parte de um parcelamento, propaga alterações para as demais parcelas PENDENTES do grupo
        if (atualizarPendentesDoGrupo && salvo.getGrupoParcelamentoId() != null) {
            atualizarDemaisParcelasPendentesDoGrupo(salvo, dto);
        }

        posProcessarAtualizacao(salvo, dto);

        return mapper.toResponseDTO(salvo);
    }

    @Override
    @Transactional
    public LancamentoResponseDTO atualizarValor(Lancamento lancamentoExistente, BigDecimal novoValor) {
        BigDecimal novoValorNormalizado = LancamentoAjusteCalculator.validarENormalizarValor(novoValor);

        Long faturaId = lancamentoExistente.getFaturaId();
        if (faturaId == null) {
            throw new RegraNegocioException("Lançamento no cartão de crédito sem fatura vinculada.");
        }

        Fatura faturaOriginal = faturaService.buscarEntidadePorId(faturaId);
        faturaOriginal.validarAbertaParaMovimentacao();

        CartaoCredito cartao = cartaoCreditoService.obterCartaoAtivo(lancamentoExistente.getCartaoCreditoId());

        BigDecimal valorAnterior = lancamentoExistente.getValor();
        BigDecimal diferencaValor = novoValorNormalizado.subtract(valorAnterior);
        if (diferencaValor.compareTo(BigDecimal.ZERO) > 0) {
            cartaoCreditoService.validarLimiteDisponivel(cartao, diferencaValor);
        }

        ajustarValorFaturaPelaDiferenca(faturaId, diferencaValor);
        LancamentoAjusteCalculator.aplicarAtualizacaoExclusivaValor(lancamentoExistente, novoValorNormalizado);

        Lancamento salvo = repository.save(lancamentoExistente);
        repository.flush();

        return mapper.toResponseDTO(salvo);
    }

    @Override
    protected void preencherEntidadesEspecificasAtualizacao(Lancamento lancamento, LancamentoUpdateDTO dto) {
        validarEPreencherRegrasCredito(lancamento, dto.cartaoCreditoId());

        CartaoCredito cartao = cartaoCreditoService.obterCartaoAtivo(lancamento.getCartaoCreditoId());
        cartaoCreditoService.validarLimiteDisponivel(cartao, lancamento.getValor());
        atribuirFaturaRecalculada(lancamento, cartao);
    }

    private boolean deveRecalcularFatura(
            Long cartaoCreditoIdOriginal,
            LocalDate dataLancamentoOriginal,
            Long faturaIdOriginal,
            LancamentoUpdateDTO dto) {
        return faturaIdOriginal == null
                || !Objects.equals(cartaoCreditoIdOriginal, dto.cartaoCreditoId())
                || !Objects.equals(dataLancamentoOriginal, dto.dataLancamento());
    }

    private void atribuirFaturaRecalculada(Lancamento lancamento, CartaoCredito cartao) {
        int offsetMeses = (lancamento.getParcelaAtual() != null && lancamento.getParcelaAtual() > 1)
                ? lancamento.getParcelaAtual() - 1
                : 0;

        Fatura faturaDestino = faturaService.obterOuCriarFaturaAbertaParaCompra(
                cartao,
                lancamento.getDataLancamento(),
                offsetMeses
        );

        lancamento.setFaturaId(faturaDestino.getId());
        lancamento.setDataVencimento(faturaDestino.getDataVencimento());
    }

    private void ajustarValorFaturaPelaDiferenca(Long faturaId, BigDecimal diferencaValor) {
        int comparacao = diferencaValor.compareTo(BigDecimal.ZERO);
        if (comparacao > 0) {
            faturaService.adicionarValorNaFatura(faturaId, diferencaValor);
        } else if (comparacao < 0) {
            faturaService.removerValorDaFatura(faturaId, diferencaValor.abs());
        }
    }

    private void validarEPreencherRegrasCredito(Lancamento lancamento, Long cartaoCreditoId) {
        if (lancamento.getTipo() != TipoLancamento.DESPESA) {
            throw new RegraNegocioException(
                    "Lançamentos no cartão de crédito devem ser exclusivamente do tipo DESPESA.");
        }

        if (lancamento.getConta() != null || lancamento.getContaDestino() != null) {
            throw new RegraNegocioException(
                    "Lançamentos no cartão de crédito não devem informar conta bancária de origem ou destino.");
        }

        if (cartaoCreditoId == null) {
            throw new RegraNegocioException(
                    "O cartão de crédito é obrigatório para lançamentos a crédito.");
        }

        lancamento.setCartaoCreditoId(cartaoCreditoId);
        // Todo lançamento de cartão nasce PENDENTE e só é efetivado quando a fatura for paga
        lancamento.setStatus(StatusLancamento.PENDENTE);
        lancamento.setDataEfetivacao(null);
    }

    @Override
    protected List<Lancamento> gerarESalvarLancamentos(Lancamento lancamentoBase, LancamentoRequestDTO dto) {
        CartaoCredito cartao = cartaoCreditoService.obterCartaoAtivo(lancamentoBase.getCartaoCreditoId());
        List<Lancamento> lancamentosSalvos = new ArrayList<>();

        if (lancamentoBase.getTipoRecorrencia() == TipoRecorrencia.PARCELADO) {
            int parcelas = dto.quantidadeParcelas();
            BigDecimal quantidadeBD = BigDecimal.valueOf(parcelas);
            BigDecimal valorInformado = dto.valor();

            BigDecimal valorParcelaBase;
            BigDecimal restoCentavos = BigDecimal.ZERO;
            BigDecimal valorTotalCompra;

            if (dto.tipoValorParcelamento() == TipoValorParcelamento.VALOR_PARCELA) {
                valorParcelaBase = valorInformado;
                valorTotalCompra = valorInformado.multiply(quantidadeBD);
            } else {
                valorParcelaBase = valorInformado.divide(quantidadeBD, 2, RoundingMode.DOWN);
                restoCentavos = valorInformado.subtract(valorParcelaBase.multiply(quantidadeBD));
                valorTotalCompra = valorInformado;
            }

            cartaoCreditoService.validarLimiteDisponivel(cartao, valorTotalCompra);

            List<Fatura> faturasParcelas = faturaService.obterOuCriarFaturasAbertasParaParcelamento(
                    cartao,
                    lancamentoBase.getDataLancamento(),
                    parcelas
            );

            Long grupoId = null;

            for (int i = 1; i <= parcelas; i++) {
                Lancamento p = copiarLancamento(lancamentoBase);
                p.setParcelaAtual(i);
                p.setTotalParcelas(parcelas);
                p.setGrupoParcelamentoId(grupoId);
                p.setValor(i == 1 ? valorParcelaBase.add(restoCentavos) : valorParcelaBase);
                p.setStatus(StatusLancamento.PENDENTE);
                p.setDataEfetivacao(null);
                // Mantém a mesma dataLancamento (data da compra original) em todas as parcelas
                p.setDataLancamento(lancamentoBase.getDataLancamento());

                Fatura faturaParcela = faturasParcelas.get(i - 1);
                p.setFaturaId(faturaParcela.getId());
                p.setDataVencimento(faturaParcela.getDataVencimento());

                Lancamento salvo = repository.save(p);
                if (i == 1) {
                    grupoId = salvo.getId();
                    salvo.setGrupoParcelamentoId(grupoId);
                }
                lancamentosSalvos.add(salvo);
            }
        } else {
            cartaoCreditoService.validarLimiteDisponivel(cartao, lancamentoBase.getValor());

            lancamentoBase.setParcelaAtual(1);
            lancamentoBase.setTotalParcelas(1);
            lancamentoBase.setGrupoParcelamentoId(null);

            Fatura fatura = faturaService.obterOuCriarFaturaAbertaParaCompra(
                    cartao,
                    lancamentoBase.getDataLancamento(),
                    0
            );
            lancamentoBase.setFaturaId(fatura.getId());
            lancamentoBase.setDataVencimento(fatura.getDataVencimento());

            lancamentosSalvos.add(repository.save(lancamentoBase));
        }

        return lancamentosSalvos;
    }

    @Override
    protected void posProcessar(List<Lancamento> lancamentosSalvos) {
        Map<Long, BigDecimal> deltasPorFatura = new LinkedHashMap<>();
        for (Lancamento salvo : lancamentosSalvos) {
            if (salvo.getFaturaId() != null) {
                deltasPorFatura.merge(salvo.getFaturaId(), salvo.getValor(), BigDecimal::add);
            }
        }
        faturaService.aplicarDeltasNasFaturas(deltasPorFatura);
    }

    @Override
    protected void reverterImpactoFinanceiro(Lancamento lancamentoAntigo) {
        if (lancamentoAntigo.getFaturaId() != null) {
            faturaService.removerValorDaFatura(lancamentoAntigo.getFaturaId(), lancamentoAntigo.getValor());
        }
    }

    @Override
    protected Lancamento atualizarESalvarLancamento(Lancamento lancamento) {
        Lancamento salvo = repository.save(lancamento);
        repository.flush();
        faturaService.adicionarValorNaFatura(salvo.getFaturaId(), salvo.getValor());
        return salvo;
    }

    @Override
    protected void atualizarDemaisParcelasPendentesDoGrupo(Lancamento lancamentoAlvo, LancamentoUpdateDTO dto) {
        List<Lancamento> pendentesDoGrupo = repository.findByGrupoParcelamentoIdAndStatusAndIdNot(
                lancamentoAlvo.getGrupoParcelamentoId(),
                StatusLancamento.PENDENTE,
                lancamentoAlvo.getId()
        );
        if (pendentesDoGrupo.isEmpty()) {
            return;
        }

        Set<Long> faturaIds = pendentesDoGrupo.stream()
                .map(Lancamento::getFaturaId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Fatura> faturasPorId = faturaService.buscarEntidadesPorIds(faturaIds);

        List<Lancamento> parcelasEmFaturaAberta = new ArrayList<>();
        Map<Long, BigDecimal> deltasEstorno = new LinkedHashMap<>();
        for (Lancamento pendente : pendentesDoGrupo) {
            if (pendente.getFaturaId() != null) {
                Fatura fatura = faturasPorId.get(pendente.getFaturaId());
                if (fatura != null && fatura.isAberta()) {
                    deltasEstorno.merge(pendente.getFaturaId(), pendente.getValor().negate(), BigDecimal::add);
                    parcelasEmFaturaAberta.add(pendente);
                }
            }
        }

        if (parcelasEmFaturaAberta.isEmpty()) {
            return;
        }

        faturaService.aplicarDeltasNasFaturas(deltasEstorno);

        CartaoCredito cartao = cartaoCreditoService.obterCartaoAtivo(lancamentoAlvo.getCartaoCreditoId());
        BigDecimal valorTotalAdicional = lancamentoAlvo.getValor()
                .multiply(BigDecimal.valueOf(parcelasEmFaturaAberta.size()));
        cartaoCreditoService.validarLimiteDisponivel(cartao, valorTotalAdicional);

        Map<Long, BigDecimal> deltasAdicao = new LinkedHashMap<>();
        for (Lancamento pendente : parcelasEmFaturaAberta) {
            boolean mudouCartao = !lancamentoAlvo.getCartaoCreditoId().equals(pendente.getCartaoCreditoId());

            pendente.setDescricao(lancamentoAlvo.getDescricao());
            pendente.setValor(lancamentoAlvo.getValor());
            pendente.setCategoria(lancamentoAlvo.getCategoria());
            pendente.setSubcategoria(lancamentoAlvo.getSubcategoria());
            pendente.setObservacoes(lancamentoAlvo.getObservacoes());
            pendente.setCartaoCreditoId(lancamentoAlvo.getCartaoCreditoId());
            pendente.setDocumentoFiscalId(lancamentoAlvo.getDocumentoFiscalId());

            if (mudouCartao) {
                int offsetMeses = (pendente.getParcelaAtual() != null && pendente.getParcelaAtual() > 1)
                        ? pendente.getParcelaAtual() - 1
                        : 0;
                Fatura novaFatura = faturaService.obterOuCriarFaturaAbertaParaCompra(
                        cartao,
                        pendente.getDataLancamento(),
                        offsetMeses
                );
                pendente.setFaturaId(novaFatura.getId());
                pendente.setDataVencimento(novaFatura.getDataVencimento());
            }

            deltasAdicao.merge(pendente.getFaturaId(), pendente.getValor(), BigDecimal::add);
        }

        faturaService.aplicarDeltasNasFaturas(deltasAdicao);
        repository.saveAll(parcelasEmFaturaAberta);
        repository.flush();
    }

    @Override
    protected void excluirDemaisParcelasPendentesDoGrupo(Lancamento lancamentoAlvo) {
        List<Lancamento> pendentesDoGrupo = repository.findByGrupoParcelamentoIdAndStatusAndIdNot(
                lancamentoAlvo.getGrupoParcelamentoId(),
                StatusLancamento.PENDENTE,
                lancamentoAlvo.getId()
        );
        if (!pendentesDoGrupo.isEmpty()) {
            Set<Long> faturaIds = pendentesDoGrupo.stream()
                    .map(Lancamento::getFaturaId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            Map<Long, Fatura> faturasPorId = faturaService.buscarEntidadesPorIds(faturaIds);

            List<Lancamento> parcelasEmFaturaAberta = new ArrayList<>();
            Map<Long, BigDecimal> deltasEstorno = new LinkedHashMap<>();
            for (Lancamento pendente : pendentesDoGrupo) {
                if (pendente.getFaturaId() != null) {
                    Fatura fatura = faturasPorId.get(pendente.getFaturaId());
                    if (fatura != null && fatura.isAberta()) {
                        deltasEstorno.merge(pendente.getFaturaId(), pendente.getValor().negate(), BigDecimal::add);
                        parcelasEmFaturaAberta.add(pendente);
                    }
                }
            }
            if (!parcelasEmFaturaAberta.isEmpty()) {
                faturaService.aplicarDeltasNasFaturas(deltasEstorno);
                repository.deleteAll(parcelasEmFaturaAberta);
            }
        }
    }

    @Override
    protected void posProcessarAtualizacao(Lancamento salvo, LancamentoUpdateDTO dto) {
    }

    @Override
    protected void posProcessarExclusao(Lancamento lancamento) {
    }
}

