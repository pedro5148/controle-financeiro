package meufinanceiro_api.financeiro.service.strategy;

import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.domain.RecebimentoReceita;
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
import meufinanceiro_api.financeiro.repository.RecebimentoReceitaRepository;
import meufinanceiro_api.financeiro.repository.SubcategoriaRepository;
import meufinanceiro_api.financeiro.service.LancamentoAjusteCalculator;
import meufinanceiro_api.financeiro.service.RecorrenciaDespesaService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
public class LancamentoNormalStrategy extends AbstractLancamentoStrategy {

    private final RecorrenciaDespesaService recorrenciaDespesaService;
    private final RecebimentoReceitaRepository recebimentoReceitaRepository;

    public LancamentoNormalStrategy(LancamentoRepository repository,
            ContaRepository contaRepository,
            CategoriaRepository categoriaRepository,
            SubcategoriaRepository subcategoriaRepository,
            LancamentoMapper mapper,
            RecorrenciaDespesaService recorrenciaDespesaService) {
        this(repository, contaRepository, categoriaRepository, subcategoriaRepository, mapper, recorrenciaDespesaService, null);
    }

    @Autowired
    public LancamentoNormalStrategy(LancamentoRepository repository,
            ContaRepository contaRepository,
            CategoriaRepository categoriaRepository,
            SubcategoriaRepository subcategoriaRepository,
            LancamentoMapper mapper,
            RecorrenciaDespesaService recorrenciaDespesaService,
            RecebimentoReceitaRepository recebimentoReceitaRepository) {
        super(repository, contaRepository, categoriaRepository, subcategoriaRepository, mapper);
        this.recorrenciaDespesaService = Objects.requireNonNull(
                recorrenciaDespesaService, "recorrenciaDespesaService é obrigatório");
        this.recebimentoReceitaRepository = recebimentoReceitaRepository;
    }

    @Override
    public boolean isApplicable(LancamentoRequestDTO dto) {
        return dto.cartaoCreditoId() == null;
    }

    @Override
    public boolean isApplicable(LancamentoUpdateDTO dto) {
        return dto.cartaoCreditoId() == null;
    }

    @Override
    public boolean isApplicable(Lancamento lancamento) {
        return lancamento.getCartaoCreditoId() == null;
    }

    @Override
    protected void preencherEntidadesEspecificas(Lancamento lancamento, LancamentoRequestDTO dto) {
        validarEPreencherRegrasNormais(lancamento, dto.cartaoCreditoId());
    }

    @Override
    protected void preencherEntidadesEspecificasAtualizacao(Lancamento lancamento, LancamentoUpdateDTO dto) {
        validarEPreencherRegrasNormais(lancamento, dto.cartaoCreditoId());
    }

    private void validarEPreencherRegrasNormais(Lancamento lancamento, Long cartaoCreditoId) {
        if (lancamento.getDataVencimento() == null) {
            throw new RegraNegocioException(
                    "A data de vencimento é obrigatória para lançamentos que não sejam no cartão de crédito.");
        }

        if (lancamento.getStatus() == null) {
            throw new RegraNegocioException(
                    "O status é obrigatório para lançamentos que não sejam no cartão de crédito.");
        }

        if (lancamento.getConta() == null || lancamento.getConta().getId() == null) {
            throw new RegraNegocioException(
                    "A conta de origem é obrigatória para lançamentos que não sejam no cartão de crédito.");
        }

        if (cartaoCreditoId != null) {
            throw new RegraNegocioException(
                    "Lançamentos em conta bancária não devem informar cartão de crédito.");
        }

        lancamento.setFaturaId(null);
        lancamento.setCartaoCreditoId(null);
    }

    @Override
    protected List<Lancamento> gerarESalvarLancamentos(Lancamento lancamentoBase, LancamentoRequestDTO dto) {
        List<Lancamento> lancamentosSalvos = new ArrayList<>();

        if (lancamentoBase.getTipoRecorrencia() == TipoRecorrencia.PARCELADO) {
            int parcelas = dto.quantidadeParcelas();
            BigDecimal quantidadeBD = BigDecimal.valueOf(parcelas);
            BigDecimal valorInformado = lancamentoBase.getValor();

            BigDecimal valorParcelaBase;
            BigDecimal restoCentavos = BigDecimal.ZERO;

            if (dto.tipoValorParcelamento() == TipoValorParcelamento.VALOR_PARCELA) {
                valorParcelaBase = valorInformado;
            } else {
                // VALOR_TOTAL: divide pelas parcelas e aloca eventual diferença de centavos na 1ª parcela
                valorParcelaBase = valorInformado.divide(quantidadeBD, 2, RoundingMode.DOWN);
                restoCentavos = valorInformado.subtract(valorParcelaBase.multiply(quantidadeBD));
            }

            Long grupoId = null;

            for (int i = 1; i <= parcelas; i++) {
                Lancamento p = copiarLancamento(lancamentoBase);
                p.setParcelaAtual(i);
                p.setTotalParcelas(parcelas);
                p.setGrupoParcelamentoId(grupoId);
                p.setValor(i == 1 ? valorParcelaBase.add(restoCentavos) : valorParcelaBase);
                p.setStatus(i == 1 ? lancamentoBase.getStatus() : StatusLancamento.PENDENTE);

                if (i > 1) {
                    p.setDataLancamento(lancamentoBase.getDataLancamento().plusMonths(i - 1));
                    p.setDataVencimento(lancamentoBase.getDataVencimento().plusMonths(i - 1));
                    p.setDataEfetivacao(null);
                }

                Lancamento salvo = repository.save(p);
                if (i == 1) {
                    grupoId = salvo.getId();
                    salvo.setGrupoParcelamentoId(grupoId);
                }
                lancamentosSalvos.add(salvo);
            }
        } else if (lancamentoBase.getTipoRecorrencia() == TipoRecorrencia.FIXO_MENSAL) {
            return recorrenciaDespesaService.criarApartirDeLancamento(lancamentoBase, dto);
        } else {
            // Lançamento avulso (NENHUMA)
            lancamentoBase.setParcelaAtual(1);
            lancamentoBase.setTotalParcelas(1);
            lancamentoBase.setGrupoParcelamentoId(null);
            lancamentosSalvos.add(repository.save(lancamentoBase));
        }
        return lancamentosSalvos;
    }

    @Override
    protected void posProcessar(List<Lancamento> lancamentosSalvos) {
        for (Lancamento salvo : lancamentosSalvos) {
            if (salvo.getStatus() != StatusLancamento.EFETIVADO) {
                continue;
            }

            if (salvo.getConta() == null || salvo.getConta().getId() == null) {
                throw new RegraNegocioException(
                        "A conta de origem é obrigatória para despesas, receitas e transferências.");
            }

            BigDecimal valor = salvo.getValor();

            if (salvo.getTipo() == TipoLancamento.RECEITA) {
                salvo.getConta().creditar(valor);
            } else if (salvo.getTipo() == TipoLancamento.DESPESA) {
                salvo.getConta().debitar(valor);
            } else if (salvo.getTipo() == TipoLancamento.TRANSFERENCIA) {
                if (salvo.getContaDestino() == null || salvo.getContaDestino().getId() == null) {
                    throw new RegraNegocioException("A conta de destino é obrigatória para transferências.");
                }
                salvo.getConta().debitar(valor);
                salvo.getContaDestino().creditar(valor);
            }
        }
    }

    @Override
    @Transactional
    public LancamentoResponseDTO atualizar(Lancamento lancamentoExistente, LancamentoUpdateDTO dto, boolean atualizarPendentesDoGrupo) {
        if (lancamentoExistente.getTipoRecorrencia() == TipoRecorrencia.FIXO_MENSAL) {
            if (atualizarPendentesDoGrupo) {
                throw new RegraNegocioException(
                        "Para editar a partir de uma competência em uma despesa fixa mensal, utilize o endpoint de recorrências.");
            }
            if (dto.tipo() != TipoLancamento.DESPESA) {
                throw new RegraNegocioException(
                        "Uma ocorrência de despesa fixa mensal deve permanecer do tipo DESPESA.");
            }
        }

        if (lancamentoExistente.possuiRecebimentosRegistrados()) {
            return atualizarReceitaComRecebimentos(lancamentoExistente, dto, atualizarPendentesDoGrupo);
        }

        StatusLancamento statusAnterior = lancamentoExistente.getStatus();
        TipoLancamento tipoAnterior = lancamentoExistente.getTipo();
        BigDecimal valorAnterior = lancamentoExistente.getValor();
        Conta contaAnterior = lancamentoExistente.getConta();
        Conta contaDestinoAnterior = lancamentoExistente.getContaDestino();

        // Mescla e valida todos os novos dados (incluindo recálculo de ajuste) antes de alterar saldos
        mapper.atualizarEntidade(dto, lancamentoExistente);
        preencherEntidadesComunsAtualizacao(lancamentoExistente, dto);
        preencherEntidadesEspecificasAtualizacao(lancamentoExistente, dto);

        Lancamento salvo = repository.save(lancamentoExistente);
        repository.flush();

        boolean mesmaDespesaEfetivadaMesmaConta = statusAnterior == StatusLancamento.EFETIVADO
                && salvo.getStatus() == StatusLancamento.EFETIVADO
                && tipoAnterior == TipoLancamento.DESPESA
                && salvo.getTipo() == TipoLancamento.DESPESA
                && contaAnterior != null
                && salvo.getConta() != null
                && (contaAnterior == salvo.getConta()
                || Objects.equals(contaAnterior.getId(), salvo.getConta().getId()));

        if (mesmaDespesaEfetivadaMesmaConta) {
            BigDecimal diferenca = salvo.getValor().subtract(valorAnterior);
            int comparacao = diferenca.compareTo(BigDecimal.ZERO);
            if (comparacao > 0) {
                salvo.getConta().debitar(diferenca);
            } else if (comparacao < 0) {
                salvo.getConta().creditar(diferenca.abs());
            }
        } else {
            reverterImpactoFinanceiro(statusAnterior, tipoAnterior, valorAnterior, contaAnterior, contaDestinoAnterior);
            aplicarImpactoFinanceiro(salvo);
        }

        if (atualizarPendentesDoGrupo && salvo.getGrupoParcelamentoId() != null) {
            atualizarDemaisParcelasPendentesDoGrupo(salvo, dto);
        }

        posProcessarAtualizacao(salvo, dto);

        return mapper.toResponseDTO(salvo);
    }

    @Override
    @Transactional
    public LancamentoResponseDTO atualizarValor(Lancamento lancamentoExistente, BigDecimal novoValor) {
        if (lancamentoExistente.possuiRecebimentosRegistrados()) {
            BigDecimal valorRecebido = lancamentoExistente.getValorRecebidoSeguro();
            LancamentoAjusteCalculator.aplicarAtualizacaoExclusivaValor(lancamentoExistente, novoValor);

            if (lancamentoExistente.getValor().compareTo(valorRecebido) < 0) {
                throw new RegraNegocioException(String.format(
                        "O valor previsto da receita (R$ %s) não pode ser menor que o total já recebido (R$ %s). Estorne os recebimentos antes de reduzir o valor.",
                        lancamentoExistente.getValor(), valorRecebido));
            }

            ajustarStatusConformeValorRecebido(lancamentoExistente);
            Lancamento salvo = repository.save(lancamentoExistente);
            repository.flush();
            return mapper.toResponseDTO(salvo);
        }

        BigDecimal valorAnterior = lancamentoExistente.getValor();

        LancamentoAjusteCalculator.aplicarAtualizacaoExclusivaValor(lancamentoExistente, novoValor);

        Lancamento salvo = repository.save(lancamentoExistente);
        repository.flush();

        if (salvo.getStatus() == StatusLancamento.EFETIVADO) {
            BigDecimal diferenca = salvo.getValor().subtract(valorAnterior);
            int comparacao = diferenca.compareTo(BigDecimal.ZERO);
            if (comparacao != 0) {
                switch (salvo.getTipo()) {
                    case DESPESA -> {
                        if (comparacao > 0) {
                            salvo.getConta().debitar(diferenca);
                        } else {
                            salvo.getConta().creditar(diferenca.abs());
                        }
                    }
                    case RECEITA -> {
                        if (comparacao > 0) {
                            salvo.getConta().creditar(diferenca);
                        } else {
                            salvo.getConta().debitar(diferenca.abs());
                        }
                    }
                    case TRANSFERENCIA -> {
                        if (comparacao > 0) {
                            salvo.getConta().debitar(diferenca);
                            salvo.getContaDestino().creditar(diferenca);
                        } else {
                            salvo.getConta().creditar(diferenca.abs());
                            salvo.getContaDestino().debitar(diferenca.abs());
                        }
                    }
                }
            }
        }

        return mapper.toResponseDTO(salvo);
    }

    @Override
    protected void reverterImpactoFinanceiro(Lancamento lancamentoAntigo) {
        reverterImpactoFinanceiro(
                lancamentoAntigo.getStatus(),
                lancamentoAntigo.getTipo(),
                lancamentoAntigo.getValor(),
                lancamentoAntigo.getConta(),
                lancamentoAntigo.getContaDestino()
        );
    }

    private void reverterImpactoFinanceiro(
            StatusLancamento status,
            TipoLancamento tipo,
            BigDecimal valor,
            Conta conta,
            Conta contaDestino) {
        // Se o lançamento não estava efetivado no passado, ele nunca alterou o saldo.
        if (status != StatusLancamento.EFETIVADO) {
            return;
        }

        // Operação INVERSA ao que foi feito na criação
        switch (tipo) {
            case DESPESA -> conta.creditar(valor);
            case RECEITA -> conta.debitar(valor);
            case TRANSFERENCIA -> {
                conta.creditar(valor); // Devolve para a origem
                contaDestino.debitar(valor); // Tira do destino
            }
        }
    }

    private void aplicarImpactoFinanceiro(Lancamento lancamento) {
        if (lancamento.getStatus() != StatusLancamento.EFETIVADO) {
            return;
        }

        BigDecimal novoValor = lancamento.getValor();
        switch (lancamento.getTipo()) {
            case DESPESA -> lancamento.getConta().debitar(novoValor);
            case RECEITA -> lancamento.getConta().creditar(novoValor);
            case TRANSFERENCIA -> {
                lancamento.getConta().debitar(novoValor); // Tira da origem
                lancamento.getContaDestino().creditar(novoValor); // Coloca no destino
            }
        }
    }

    @Override
    protected Lancamento atualizarESalvarLancamento(Lancamento lancamento) {
        Lancamento salvo = repository.save(lancamento);
        repository.flush();
        aplicarImpactoFinanceiro(salvo);
        return salvo;
    }

    @Override
    protected void posProcessarAtualizacao(Lancamento salvo, LancamentoUpdateDTO dto) {
    }

    private LancamentoResponseDTO atualizarReceitaComRecebimentos(
            Lancamento lancamentoExistente,
            LancamentoUpdateDTO dto,
            boolean atualizarPendentesDoGrupo) {
        if (dto.tipo() != TipoLancamento.RECEITA) {
            throw new RegraNegocioException(
                    "Não é possível alterar o tipo de uma receita que possui recebimentos registrados.");
        }

        StatusLancamento statusAnterior = lancamentoExistente.getStatus();
        LocalDate dataEfetivacaoAnterior = lancamentoExistente.getDataEfetivacao();
        BigDecimal valorRecebido = lancamentoExistente.getValorRecebidoSeguro();

        mapper.atualizarEntidade(dto, lancamentoExistente);
        preencherEntidadesComunsAtualizacao(lancamentoExistente, dto);
        preencherEntidadesEspecificasAtualizacao(lancamentoExistente, dto);

        BigDecimal novoValor = lancamentoExistente.getValor();
        if (novoValor.compareTo(valorRecebido) < 0) {
            throw new RegraNegocioException(String.format(
                    "O valor previsto da receita (R$ %s) não pode ser menor que o total já recebido (R$ %s). Estorne os recebimentos antes de reduzir o valor.",
                    novoValor, valorRecebido));
        }

        int comparacao = novoValor.compareTo(valorRecebido);
        if (comparacao > 0 && statusAnterior == StatusLancamento.PENDENTE && dto.status() == StatusLancamento.EFETIVADO) {
            throw new RegraNegocioException(
                    "O status de uma receita com recebimentos parciais é controlado automaticamente pelos recebimentos. Registre um recebimento para quitar o saldo restante.");
        }
        if (comparacao == 0 && statusAnterior == StatusLancamento.EFETIVADO && dto.status() == StatusLancamento.PENDENTE) {
            throw new RegraNegocioException(
                    "O status de uma receita quitada por recebimentos é controlado automaticamente. Estorne um recebimento para reabri-la.");
        }

        if (comparacao == 0) {
            lancamentoExistente.setStatus(StatusLancamento.EFETIVADO);
            lancamentoExistente.setDataEfetivacao(
                    dataEfetivacaoAnterior != null ? dataEfetivacaoAnterior : obterDataUltimoRecebimento(lancamentoExistente.getId()));
        } else {
            lancamentoExistente.setStatus(StatusLancamento.PENDENTE);
            lancamentoExistente.setDataEfetivacao(null);
        }

        Lancamento salvo = repository.save(lancamentoExistente);
        repository.flush();

        if (atualizarPendentesDoGrupo && salvo.getGrupoParcelamentoId() != null) {
            atualizarDemaisParcelasPendentesDoGrupo(salvo, dto);
        }

        posProcessarAtualizacao(salvo, dto);
        return mapper.toResponseDTO(salvo);
    }

    private void ajustarStatusConformeValorRecebido(Lancamento lancamento) {
        int comparacao = lancamento.getValor().compareTo(lancamento.getValorRecebidoSeguro());
        if (comparacao == 0) {
            lancamento.setStatus(StatusLancamento.EFETIVADO);
            if (lancamento.getDataEfetivacao() == null) {
                lancamento.setDataEfetivacao(obterDataUltimoRecebimento(lancamento.getId()));
            }
        } else {
            lancamento.setStatus(StatusLancamento.PENDENTE);
            lancamento.setDataEfetivacao(null);
        }
    }

    @Override
    protected LocalDate obterDataUltimoRecebimento(Long lancamentoId) {
        if (recebimentoReceitaRepository != null && lancamentoId != null) {
            return recebimentoReceitaRepository.findFirstByLancamentoIdOrderByDataRecebimentoDescIdDesc(lancamentoId)
                    .map(RecebimentoReceita::getDataRecebimento)
                    .orElse(LocalDate.now());
        }
        return LocalDate.now();
    }

    @Override
    protected void posProcessarExclusao(Lancamento lancamento) {
        if (lancamento.getRecorrenciaId() != null && lancamento.getCompetenciaMensal() != null) {
            recorrenciaDespesaService.registrarExcecaoCompetencia(
                    lancamento.getRecorrenciaId(),
                    lancamento.getCompetenciaMensal());
        }
    }
}