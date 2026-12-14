package meufinanceiro_api.financeiro.service.strategy;

import jakarta.persistence.EntityNotFoundException;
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
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.mapper.LancamentoMapper;
import meufinanceiro_api.financeiro.repository.CategoriaRepository;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.SubcategoriaRepository;
import meufinanceiro_api.financeiro.service.LancamentoAjusteCalculator;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

public abstract class AbstractLancamentoStrategy implements LancamentoStrategy{
    protected final LancamentoRepository repository;
    protected final ContaRepository contaRepository;
    protected final CategoriaRepository categoriaRepository;
    protected final SubcategoriaRepository subcategoriaRepository;
    protected final LancamentoMapper mapper;

    public AbstractLancamentoStrategy(LancamentoRepository repository,
                                      ContaRepository contaRepository,
                                      CategoriaRepository categoriaRepository,
                                      SubcategoriaRepository subcategoriaRepository,
                                      LancamentoMapper mapper) {
        this.repository = repository;
        this.contaRepository = contaRepository;
        this.categoriaRepository = categoriaRepository;
        this.subcategoriaRepository = subcategoriaRepository;
        this.mapper = mapper;
    }

    @Override
    @Transactional
    public List<LancamentoResponseDTO> processar(LancamentoRequestDTO dto) {
        Lancamento lancamentoBase = mapper.toEntity(dto);
        preencherEntidadesComuns(lancamentoBase, dto);
        preencherEntidadesEspecificas(lancamentoBase, dto);
        List<Lancamento> lancamentosSalvos = gerarESalvarLancamentos(lancamentoBase, dto);
        posProcessar(lancamentosSalvos);

        return lancamentosSalvos.stream().map(mapper::toResponseDTO).toList();
    }

    @Override
    @Transactional
    public LancamentoResponseDTO atualizar(Lancamento lancamentoExistente, LancamentoUpdateDTO dto, boolean atualizarPendentesDoGrupo) {
        // Fase 1: Estorno financeiro do estado atual (antes da mutação)
        reverterImpactoFinanceiro(lancamentoExistente);

        // Fase 2: Mesclagem e validação dos novos dados (preservando metadados de parcelamento)
        mapper.atualizarEntidade(dto, lancamentoExistente);
        preencherEntidadesComunsAtualizacao(lancamentoExistente, dto);
        preencherEntidadesEspecificasAtualizacao(lancamentoExistente, dto);

        // Fase 3: Efetivação do novo estado financeiro e persistência
        Lancamento salvo = atualizarESalvarLancamento(lancamentoExistente);

        // Fase 4: Se solicitado e fizer parte de um parcelamento, propaga alterações para as demais parcelas PENDENTES do grupo
        if (atualizarPendentesDoGrupo && salvo.getGrupoParcelamentoId() != null) {
            atualizarDemaisParcelasPendentesDoGrupo(salvo, dto);
        }

        posProcessarAtualizacao(salvo, dto);

        return mapper.toResponseDTO(salvo);
    }

    @Override
    @Transactional
    public void excluir(Lancamento lancamento, boolean excluirPendentesDoGrupo) {
        if (lancamento.possuiRecebimentosRegistrados()) {
            throw new RegraNegocioException(
                    "Não é possível excluir uma receita que possui recebimentos registrados. Estorne os recebimentos antes de excluir o lançamento.");
        }

        // 1: Reverte o impacto financeiro (devolve saldo na conta ou subtrai valor da fatura aberta)
        reverterImpactoFinanceiro(lancamento);

        // 2: Se solicitado e fizer parte de um parcelamento, remove todas as demais parcelas PENDENTES do mesmo grupo
        if (excluirPendentesDoGrupo && lancamento.getGrupoParcelamentoId() != null) {
            excluirDemaisParcelasPendentesDoGrupo(lancamento);
        }

        // 3: Remove o lançamento alvo do banco de dados
        repository.delete(lancamento);
        repository.flush();

        posProcessarExclusao(lancamento);
    }

    protected void atualizarDemaisParcelasPendentesDoGrupo(Lancamento lancamentoAlvo, LancamentoUpdateDTO dto) {
        List<Lancamento> pendentesDoGrupo = repository.findByGrupoParcelamentoIdAndStatusAndIdNot(
                lancamentoAlvo.getGrupoParcelamentoId(),
                StatusLancamento.PENDENTE,
                lancamentoAlvo.getId()
        );
        if (!pendentesDoGrupo.isEmpty()) {
            for (Lancamento pendente : pendentesDoGrupo) {
                if (pendente.possuiRecebimentosRegistrados()) {
                    if (lancamentoAlvo.getTipo() != TipoLancamento.RECEITA) {
                        throw new RegraNegocioException(
                                "Não é possível alterar o tipo do grupo pois existe parcela de receita com recebimentos registrados.");
                    }
                    if (lancamentoAlvo.getCartaoCreditoId() != null) {
                        throw new RegraNegocioException(
                                "Não é possível converter o grupo para cartão de crédito pois existe parcela de receita com recebimentos registrados.");
                    }
                    if (lancamentoAlvo.getValor().compareTo(pendente.getValorRecebidoSeguro()) < 0) {
                        throw new RegraNegocioException(String.format(
                                "Não é possível reduzir o valor do grupo para R$ %s pois existe parcela com R$ %s já recebidos. Estorne os recebimentos antes de reduzir o valor.",
                                lancamentoAlvo.getValor(), pendente.getValorRecebidoSeguro()));
                    }
                }

                pendente.setTipo(lancamentoAlvo.getTipo());
                pendente.setDescricao(lancamentoAlvo.getDescricao());
                pendente.setValor(lancamentoAlvo.getValor());
                pendente.setValorOriginal(lancamentoAlvo.getValorOriginal());
                pendente.setTipoAjuste(lancamentoAlvo.getTipoAjuste());
                pendente.setValorAjuste(lancamentoAlvo.getValorAjuste());
                pendente.setConta(lancamentoAlvo.getConta());
                pendente.setContaDestino(lancamentoAlvo.getContaDestino());
                pendente.setCategoria(lancamentoAlvo.getCategoria());
                pendente.setSubcategoria(lancamentoAlvo.getSubcategoria());
                pendente.setObservacoes(lancamentoAlvo.getObservacoes());
                pendente.setDocumentoFiscalId(lancamentoAlvo.getDocumentoFiscalId());

                if (pendente.possuiRecebimentosRegistrados()) {
                    if (pendente.getValor().compareTo(pendente.getValorRecebidoSeguro()) == 0) {
                        pendente.setStatus(StatusLancamento.EFETIVADO);
                        pendente.setDataEfetivacao(obterDataUltimoRecebimento(pendente.getId()));
                    } else {
                        pendente.setStatus(StatusLancamento.PENDENTE);
                        pendente.setDataEfetivacao(null);
                    }
                }
            }
            repository.saveAll(pendentesDoGrupo);
        }
    }

    protected LocalDate obterDataUltimoRecebimento(Long lancamentoId) {
        return LocalDate.now();
    }

    protected void excluirDemaisParcelasPendentesDoGrupo(Lancamento lancamentoAlvo) {
        List<Lancamento> pendentesDoGrupo = repository.findByGrupoParcelamentoIdAndStatusAndIdNot(
                lancamentoAlvo.getGrupoParcelamentoId(),
                StatusLancamento.PENDENTE,
                lancamentoAlvo.getId()
        );
        if (!pendentesDoGrupo.isEmpty()) {
            for (Lancamento pendente : pendentesDoGrupo) {
                if (pendente.possuiRecebimentosRegistrados()) {
                    throw new RegraNegocioException(
                            "Não é possível excluir o grupo pois existe parcela de receita com recebimentos registrados. Estorne os recebimentos antes de excluir.");
                }
                reverterImpactoFinanceiro(pendente);
            }
            repository.deleteAll(pendentesDoGrupo);
        }
    }

    protected abstract void posProcessarExclusao(Lancamento lancamento);
    protected abstract void reverterImpactoFinanceiro(Lancamento lancamentoAntigo);
    protected abstract Lancamento atualizarESalvarLancamento(Lancamento lancamento);
    protected abstract void posProcessarAtualizacao(Lancamento salvo, LancamentoUpdateDTO dto);

    protected void preencherEntidadesComuns(Lancamento lancamento, LancamentoRequestDTO dto) {
        // Validação de recorrência e parcelamento (exclusiva da criação em lote)
        if (dto.tipoRecorrencia() == TipoRecorrencia.PARCELADO) {
            if (dto.quantidadeParcelas() == null || dto.quantidadeParcelas() <= 1) {
                throw new RegraNegocioException("Para lançamentos parcelados, a quantidade de parcelas deve ser maior que 1.");
            }
            if (dto.tipoValorParcelamento() == null) {
                throw new RegraNegocioException("Para lançamentos parcelados, informe se o valor corresponde ao VALOR_TOTAL ou VALOR_PARCELA.");
            }
        } else if (dto.tipoRecorrencia() == TipoRecorrencia.FIXO_MENSAL) {
            if (dto.quantidadeParcelas() != null || dto.tipoValorParcelamento() != null) {
                throw new RegraNegocioException("Lançamentos fixos mensais não podem informar quantidade de parcelas nem tipo de valor de parcelamento.");
            }
            if (dto.tipo() != TipoLancamento.DESPESA && dto.tipo() != TipoLancamento.RECEITA) {
                throw new RegraNegocioException("Lançamentos fixos mensais são permitidos apenas para os tipos DESPESA e RECEITA.");
            }
            if (dto.cartaoCreditoId() != null) {
                throw new RegraNegocioException("Lançamentos fixos mensais não são suportados no cartão de crédito.");
            }
        } else {
            if (dto.quantidadeParcelas() != null || dto.tipoValorParcelamento() != null) {
                throw new RegraNegocioException("A quantidade de parcelas e o tipo de valor do parcelamento só devem ser informados para lançamentos PARCELADOS.");
            }
        }

        LancamentoAjusteCalculator.aplicarAjuste(
                lancamento,
                dto.tipo(),
                dto.cartaoCreditoId(),
                dto.valor(),
                dto.valorOriginal(),
                dto.tipoAjuste(),
                dto.valorAjuste()
        );

        preencherEntidadesBase(
                lancamento,
                dto.tipo(),
                dto.status(),
                dto.dataLancamento(),
                dto.dataEfetivacao(),
                dto.contaId(),
                dto.contaDestinoId(),
                dto.categoriaId(),
                dto.subcategoriaId()
        );
    }

    protected void preencherEntidadesComunsAtualizacao(Lancamento lancamento, LancamentoUpdateDTO dto) {
        LancamentoAjusteCalculator.aplicarAjuste(
                lancamento,
                dto.tipo(),
                dto.cartaoCreditoId(),
                dto.valor(),
                dto.valorOriginal(),
                dto.tipoAjuste(),
                dto.valorAjuste()
        );

        preencherEntidadesBase(
                lancamento,
                dto.tipo(),
                dto.status(),
                dto.dataLancamento(),
                dto.dataEfetivacao(),
                dto.contaId(),
                dto.contaDestinoId(),
                dto.categoriaId(),
                dto.subcategoriaId()
        );
    }

    private void preencherEntidadesBase(
            Lancamento lancamento,
            TipoLancamento tipo,
            StatusLancamento status,
            LocalDate dataLancamento,
            LocalDate dataEfetivacao,
            Long contaId,
            Long contaDestinoId,
            Long categoriaId,
            Long subcategoriaId) {

        // 1. Coerência entre status e dataEfetivacao
        if (status == StatusLancamento.EFETIVADO) {
            lancamento.setDataEfetivacao(dataEfetivacao != null ? dataEfetivacao : dataLancamento);
        } else {
            lancamento.setDataEfetivacao(null);
        }

        // 2. Conta de origem
        if (contaId != null) {
            Conta conta = contaRepository.findById(contaId)
                    .orElseThrow(() -> new EntityNotFoundException("Conta não encontrada"));
            if (!conta.isAtivo()) {
                throw new RegraNegocioException("Não é possível realizar lançamentos em uma conta inativa.");
            }
            lancamento.setConta(conta);
        } else {
            lancamento.setConta(null);
        }

        // 3. Coerência de Conta de destino conforme o tipo de lançamento
        if (tipo == TipoLancamento.TRANSFERENCIA) {
            if (contaDestinoId == null) {
                throw new RegraNegocioException("A conta de destino é obrigatória para transferências.");
            }
            if (contaDestinoId.equals(contaId)) {
                throw new RegraNegocioException("A conta de destino deve ser diferente da conta de origem.");
            }
            Conta contaDestino = contaRepository.findById(contaDestinoId)
                    .orElseThrow(() -> new EntityNotFoundException("Conta de destino não encontrada"));
            if (!contaDestino.isAtivo()) {
                throw new RegraNegocioException("Não é possível realizar transferências para uma conta inativa.");
            }
            lancamento.setContaDestino(contaDestino);
        } else {
            if (contaDestinoId != null) {
                throw new RegraNegocioException("A conta de destino só deve ser informada em lançamentos do tipo TRANSFERENCIA.");
            }
            lancamento.setContaDestino(null);
        }

        // 4. Categoria e Subcategoria
        lancamento.setCategoria(resolverCategoriaAtiva(categoriaId));
        lancamento.setSubcategoria(resolverSubcategoriaAtiva(categoriaId, subcategoriaId));
    }

    protected Categoria resolverCategoriaAtiva(Long categoriaId) {
        if (categoriaId == null) {
            throw new RegraNegocioException("Categoria é obrigatória.");
        }
        Categoria categoria = categoriaRepository.findById(categoriaId)
                .orElseThrow(() -> new EntityNotFoundException("Categoria não encontrada"));
        if (!categoria.isAtivo()) {
            throw new RegraNegocioException("Não é possível realizar lançamentos em uma categoria inativa.");
        }
        return categoria;
    }

    protected Subcategoria resolverSubcategoriaAtiva(Long categoriaId, Long subcategoriaId) {
        if (subcategoriaId == null) {
            return null;
        }
        Subcategoria sub = subcategoriaRepository.findById(subcategoriaId)
                .orElseThrow(() -> new EntityNotFoundException("Subcategoria não encontrada"));

        if (!sub.isAtivo()) {
            throw new RegraNegocioException("Não é possível realizar lançamentos em uma subcategoria inativa.");
        }

        if (!sub.getCategoria().getId().equals(categoriaId)) {
            throw new RegraNegocioException("A Subcategoria informada não pertence à Categoria selecionada.");
        }
        return sub;
    }

    protected abstract void preencherEntidadesEspecificas(Lancamento lancamento, LancamentoRequestDTO dto);
    protected abstract void preencherEntidadesEspecificasAtualizacao(Lancamento lancamento, LancamentoUpdateDTO dto);
    protected abstract void posProcessar(List<Lancamento> lancamentosSalvos);
    protected abstract List<Lancamento> gerarESalvarLancamentos(Lancamento lancamentoBase, LancamentoRequestDTO dto);
    protected Lancamento copiarLancamento(Lancamento base) {
        Lancamento copia = new Lancamento();
        copia.setTipo(base.getTipo());
        copia.setDescricao(base.getDescricao());
        copia.setValor(base.getValor());
        copia.setValorOriginal(base.getValorOriginal());
        copia.setTipoAjuste(base.getTipoAjuste());
        copia.setValorAjuste(base.getValorAjuste());
        copia.setConta(base.getConta());
        copia.setContaDestino(base.getContaDestino());
        copia.setCategoria(base.getCategoria());
        copia.setSubcategoria(base.getSubcategoria());
        copia.setDataLancamento(base.getDataLancamento());
        copia.setDataVencimento(base.getDataVencimento());
        copia.setDataEfetivacao(base.getDataEfetivacao());
        copia.setStatus(base.getStatus());
        copia.setObservacoes(base.getObservacoes());
        copia.setTipoRecorrencia(base.getTipoRecorrencia());
        copia.setParcelaAtual(base.getParcelaAtual());
        copia.setTotalParcelas(base.getTotalParcelas());
        copia.setGrupoParcelamentoId(base.getGrupoParcelamentoId());
        copia.setRecorrenciaId(base.getRecorrenciaId());
        copia.setCompetenciaMensal(base.getCompetenciaMensal());
        copia.setFaturaId(base.getFaturaId());
        copia.setCartaoCreditoId(base.getCartaoCreditoId());
        copia.setDocumentoFiscalId(base.getDocumentoFiscalId());
        return copia;
    }
}
