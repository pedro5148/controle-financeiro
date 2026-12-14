package meufinanceiro_api.financeiro.service;

import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.domain.Recorrencia;
import meufinanceiro_api.financeiro.domain.RecorrenciaVigencia;
import meufinanceiro_api.financeiro.domain.Subcategoria;
import meufinanceiro_api.financeiro.dto.EncerrarRecorrenciaRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaResponseDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaUpdateDTO;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoAjusteLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.mapper.RecorrenciaMapper;
import meufinanceiro_api.financeiro.repository.CategoriaRepository;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaExcecaoRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaVigenciaRepository;
import meufinanceiro_api.financeiro.repository.SubcategoriaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class RecorrenciaService {

    private final RecorrenciaRepository recorrenciaRepository;
    private final RecorrenciaVigenciaRepository vigenciaRepository;
    private final RecorrenciaExcecaoRepository excecaoRepository;
    private final LancamentoRepository lancamentoRepository;
    private final ContaRepository contaRepository;
    private final CategoriaRepository categoriaRepository;
    private final SubcategoriaRepository subcategoriaRepository;
    private final RecorrenciaMapper mapper;
    private final RecorrenciaGeradorService geradorService;

    @Transactional(readOnly = true)
    public List<RecorrenciaResponseDTO> listar(Boolean ativo) {
        return listar(ativo, null);
    }

    @Transactional(readOnly = true)
    public List<RecorrenciaResponseDTO> listar(Boolean ativo, TipoLancamento tipo) {
        List<Recorrencia> regras = recorrenciaRepository.findByFiltros(ativo, tipo);
        return regras.stream().map(mapper::toResponseDTO).toList();
    }

    @Transactional(readOnly = true)
    public RecorrenciaResponseDTO buscarPorId(Long id) {
        Recorrencia regra = recorrenciaRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Recorrência não encontrada."));
        return mapper.toResponseDTO(regra);
    }

    @Transactional
    public RecorrenciaResponseDTO criar(RecorrenciaRequestDTO dto) {
        TipoLancamento tipo = validarTipoRecorrencia(
                dto.tipo() != null ? dto.tipo() : TipoLancamento.DESPESA);

        Conta conta = obterContaAtiva(dto.contaId());
        Categoria categoria = obterCategoriaAtiva(dto.categoriaId());
        Subcategoria subcategoria = obterSubcategoriaAtiva(dto.subcategoriaId(), categoria.getId());

        int diaVencimento = (dto.diaVencimento() != null)
                ? dto.diaVencimento()
                : dto.primeiroVencimento().getDayOfMonth();
        boolean efetivarInicial = Boolean.TRUE.equals(dto.primeiroLancamentoEfetivado());
        StatusLancamento statusInicial = efetivarInicial ? StatusLancamento.EFETIVADO : StatusLancamento.PENDENTE;
        LocalDate dataLancamentoInicial = (dto.dataLancamento() != null)
                ? dto.dataLancamento()
                : dto.primeiroVencimento();

        BigDecimal valorMensal = LancamentoAjusteCalculator.validarENormalizarValor(dto.valorMensal());

        ResultadoCriacao resultado = criarRegraELancamentosIniciais(new CriacaoRecorrenciaInput(
                tipo,
                dto.descricao(),
                valorMensal,
                conta,
                categoria,
                subcategoria,
                dto.observacoes(),
                dto.primeiroVencimento(),
                diaVencimento,
                dataLancamentoInicial,
                statusInicial,
                efetivarInicial ? dto.dataEfetivacaoInicial() : null,
                valorMensal,
                valorMensal,
                TipoAjusteLancamento.NENHUM,
                LancamentoAjusteCalculator.ZERO_MONETARIO,
                null
        ));

        if (efetivarInicial && !resultado.lancamentos().isEmpty()) {
            BigDecimal valorInicial = resultado.lancamentos().get(0).getValor();
            if (tipo == TipoLancamento.RECEITA) {
                conta.creditar(valorInicial);
            } else {
                conta.debitar(valorInicial);
            }
        }

        return mapper.toResponseDTO(resultado.regra());
    }

    @Transactional
    public List<Lancamento> criarApartirDeLancamento(Lancamento lancamentoBase, LancamentoRequestDTO dto) {
        TipoLancamento tipo = validarTipoRecorrencia(lancamentoBase.getTipo());
        if (dto.cartaoCreditoId() != null) {
            throw new RegraNegocioException("Lançamentos fixos mensais não são suportados no cartão de crédito.");
        }
        if (dto.quantidadeParcelas() != null || dto.tipoValorParcelamento() != null) {
            throw new RegraNegocioException("Lançamentos fixos mensais não podem informar quantidade de parcelas nem tipo de valor de parcelamento.");
        }

        BigDecimal valorMensal = LancamentoAjusteCalculator.validarENormalizarValor(
                lancamentoBase.getValorOriginal() != null ? lancamentoBase.getValorOriginal() : lancamentoBase.getValor());

        ResultadoCriacao resultado = criarRegraELancamentosIniciais(new CriacaoRecorrenciaInput(
                tipo,
                lancamentoBase.getDescricao(),
                valorMensal,
                lancamentoBase.getConta(),
                lancamentoBase.getCategoria(),
                lancamentoBase.getSubcategoria(),
                lancamentoBase.getObservacoes(),
                lancamentoBase.getDataVencimento(),
                lancamentoBase.getDataVencimento().getDayOfMonth(),
                lancamentoBase.getDataLancamento(),
                lancamentoBase.getStatus(),
                lancamentoBase.getDataEfetivacao(),
                lancamentoBase.getValor(),
                lancamentoBase.getValorOriginal(),
                lancamentoBase.getTipoAjuste(),
                lancamentoBase.getValorAjuste(),
                lancamentoBase.getDocumentoFiscalId()
        ));

        return resultado.lancamentos();
    }

    @Transactional
    public RecorrenciaResponseDTO atualizarAPartirDeCompetencia(Long id, RecorrenciaUpdateDTO dto) {
        Recorrencia regra = recorrenciaRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Recorrência não encontrada."));

        YearMonth competenciaInicio = Recorrencia.parseCompetencia(dto.competenciaInicio());
        if (competenciaInicio.isBefore(regra.getCompetenciaInicial())) {
            throw new RegraNegocioException(
                    "A competência de início da alteração não pode ser anterior ao primeiro vencimento da recorrência.");
        }
        if (regra.getCompetenciaEncerramento() != null) {
            YearMonth encerramento = Recorrencia.parseCompetencia(regra.getCompetenciaEncerramento());
            if (!competenciaInicio.isBefore(encerramento)) {
                throw new RegraNegocioException(
                        "Não é possível alterar a recorrência a partir de uma competência igual ou posterior ao encerramento.");
            }
        }

        String competenciaInicioStr = Recorrencia.formatarCompetencia(competenciaInicio);
        BigDecimal valorMensal = LancamentoAjusteCalculator.validarENormalizarValor(dto.valorMensal());
        validarDiaVencimento(dto.diaVencimento());

        Conta conta = obterContaAtiva(dto.contaId());
        Categoria categoria = obterCategoriaAtiva(dto.categoriaId());
        Subcategoria subcategoria = obterSubcategoriaAtiva(dto.subcategoriaId(), categoria.getId());

        // Garante que existe vigência inicial preservando os dados anteriores antes de registrar uma alteração futura
        String competenciaInicialStr = Recorrencia.formatarCompetencia(regra.getCompetenciaInicial());
        if (vigenciaRepository.findByRecorrenciaIdAndCompetenciaInicio(regra.getId(), competenciaInicialStr).isEmpty()) {
            vigenciaRepository.save(construirVigencia(
                    regra.getId(),
                    competenciaInicialStr,
                    regra.getDescricao(),
                    regra.getValorMensal(),
                    regra.getConta(),
                    regra.getCategoria(),
                    regra.getSubcategoria(),
                    regra.getObservacoes(),
                    regra.getDiaVencimento()
            ));
        }

        // Substitui vigências futuras posteriores à nova competência de início e faz upsert da vigência alvo
        vigenciaRepository.deleteByRecorrenciaIdAndCompetenciaInicioGreaterThan(regra.getId(), competenciaInicioStr);
        RecorrenciaVigencia vigencia = vigenciaRepository
                .findByRecorrenciaIdAndCompetenciaInicio(regra.getId(), competenciaInicioStr)
                .orElseGet(() -> {
                    RecorrenciaVigencia nova = new RecorrenciaVigencia();
                    nova.setRecorrenciaId(regra.getId());
                    nova.setCompetenciaInicio(competenciaInicioStr);
                    return nova;
                });

        vigencia.setDescricao(dto.descricao());
        vigencia.setValorMensal(valorMensal);
        vigencia.setConta(conta);
        vigencia.setCategoria(categoria);
        vigencia.setSubcategoria(subcategoria);
        vigencia.setObservacoes(dto.observacoes());
        vigencia.setDiaVencimento(dto.diaVencimento());
        vigenciaRepository.saveAndFlush(vigencia);

        // Atualiza o snapshot atual da regra apenas se a alteração já está em vigor na competência atual ou inicial
        YearMonth competenciaAtual = geradorService.calcularCompetenciaAtual();
        if (!competenciaInicio.isAfter(competenciaAtual)
                || !competenciaInicio.isAfter(regra.getCompetenciaInicial())) {
            regra.setDescricao(dto.descricao());
            regra.setValorMensal(valorMensal);
            regra.setConta(conta);
            regra.setCategoria(categoria);
            regra.setSubcategoria(subcategoria);
            regra.setObservacoes(dto.observacoes());
            regra.setDiaVencimento(dto.diaVencimento());
        }
        Recorrencia regraSalva = recorrenciaRepository.saveAndFlush(regra);

        List<Lancamento> pendentes = lancamentoRepository
                .findPendentesSemRecebimentosParaRecorrenciaAPartirDe(
                        regraSalva.getId(),
                        StatusLancamento.PENDENTE,
                        competenciaInicioStr
                );

        List<Lancamento> paraAtualizar = new ArrayList<>();
        for (Lancamento pendente : pendentes) {
            if (pendente.possuiRecebimentosRegistrados()) {
                continue;
            }
            YearMonth competenciaOcorrencia = Recorrencia.parseCompetencia(pendente.getCompetenciaMensal());
            LocalDate novoVencimento = Recorrencia.calcularDataVencimento(competenciaOcorrencia, dto.diaVencimento());

            pendente.setDescricao(dto.descricao());
            pendente.setValor(valorMensal);
            pendente.setValorOriginal(valorMensal);
            pendente.setTipoAjuste(TipoAjusteLancamento.NENHUM);
            pendente.setValorAjuste(LancamentoAjusteCalculator.ZERO_MONETARIO);
            pendente.setConta(conta);
            pendente.setCategoria(categoria);
            pendente.setSubcategoria(subcategoria);
            pendente.setObservacoes(dto.observacoes());
            pendente.setDataVencimento(novoVencimento);
            paraAtualizar.add(pendente);
        }

        if (!paraAtualizar.isEmpty()) {
            lancamentoRepository.saveAll(paraAtualizar);
            lancamentoRepository.flush();
        }

        return mapper.toResponseDTO(regraSalva);
    }

    @Transactional
    public RecorrenciaResponseDTO encerrar(Long id, EncerrarRecorrenciaRequestDTO dto) {
        Recorrencia regra = recorrenciaRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Recorrência não encontrada."));

        YearMonth competenciaEncerramento = Recorrencia.parseCompetencia(dto.competenciaInicio());
        String competenciaEncerramentoStr = Recorrencia.formatarCompetencia(competenciaEncerramento);

        YearMonth ultimoPermitido = competenciaEncerramento.minusMonths(1);
        YearMonth limiteJanelaAtual = geradorService.calcularCompetenciaLimiteJanela(regra);

        regra.setCompetenciaEncerramento(competenciaEncerramentoStr);
        // Mantém a regra ativa se ainda houver meses anteriores ao encerramento fora da janela atual
        regra.setAtivo(ultimoPermitido.isAfter(limiteJanelaAtual));
        Recorrencia regraSalva = recorrenciaRepository.saveAndFlush(regra);

        vigenciaRepository.deleteByRecorrenciaIdAndCompetenciaInicioGreaterThan(
                regraSalva.getId(),
                Recorrencia.formatarCompetencia(ultimoPermitido));

        boolean cancelarPendentes = dto.cancelarPendentes() == null || dto.cancelarPendentes();
        if (cancelarPendentes) {
            List<Lancamento> pendentes = lancamentoRepository
                    .findPendentesSemRecebimentosParaRecorrenciaAPartirDe(
                            regraSalva.getId(),
                            StatusLancamento.PENDENTE,
                            competenciaEncerramentoStr
                    )
                    .stream()
                    .filter(l -> !l.possuiRecebimentosRegistrados())
                    .toList();

            if (!pendentes.isEmpty()) {
                lancamentoRepository.deleteAll(pendentes);
                lancamentoRepository.flush();
            }
        }

        return mapper.toResponseDTO(regraSalva);
    }

    @Transactional
    public void registrarExcecaoCompetencia(Long recorrenciaId, String competenciaMensal) {
        if (recorrenciaId == null || competenciaMensal == null || competenciaMensal.isBlank()) {
            return;
        }
        String competenciaNormalizada = Recorrencia.formatarCompetencia(
                Recorrencia.parseCompetencia(competenciaMensal));
        excecaoRepository.inserirSeNaoExistir(recorrenciaId, competenciaNormalizada);
    }

    public int renovarJanelasAtivas() {
        List<Long> idsAtivas = recorrenciaRepository.findIdsAtivas();
        int totalGerado = 0;
        for (Long id : idsAtivas) {
            try {
                totalGerado += geradorService.renovarJanelaDaRegra(id);
            } catch (Exception ex) {
                log.error("Falha ao renovar janela da recorrência {}. As demais recorrências continuarão sendo processadas.",
                        id, ex);
            }
        }
        return totalGerado;
    }

    private ResultadoCriacao criarRegraELancamentosIniciais(CriacaoRecorrenciaInput input) {
        validarDiaVencimento(input.diaVencimento());
        BigDecimal valorMensal = LancamentoAjusteCalculator.validarENormalizarValor(input.valorMensal());

        Recorrencia regra = new Recorrencia();
        regra.setTipo(input.tipo());
        regra.setDescricao(input.descricao());
        regra.setValorMensal(valorMensal);
        regra.setConta(input.conta());
        regra.setCategoria(input.categoria());
        regra.setSubcategoria(input.subcategoria());
        regra.setObservacoes(input.observacoes());
        regra.setPrimeiroVencimento(input.primeiroVencimento());
        regra.setDiaVencimento(input.diaVencimento());
        regra.setAtivo(true);

        Recorrencia regraSalva = recorrenciaRepository.saveAndFlush(regra);

        String competenciaInicialStr = Recorrencia.formatarCompetencia(regraSalva.getCompetenciaInicial());
        vigenciaRepository.saveAndFlush(construirVigencia(
                regraSalva.getId(),
                competenciaInicialStr,
                regraSalva.getDescricao(),
                regraSalva.getValorMensal(),
                regraSalva.getConta(),
                regraSalva.getCategoria(),
                regraSalva.getSubcategoria(),
                regraSalva.getObservacoes(),
                regraSalva.getDiaVencimento()
        ));

        List<Lancamento> lancamentos = geradorService.gerarLancamentosIniciais(
                regraSalva,
                input.dataLancamentoInicial(),
                input.statusInicial(),
                input.dataEfetivacaoInicial(),
                input.valorInicial(),
                input.valorOriginalInicial(),
                input.tipoAjusteInicial(),
                input.valorAjusteInicial(),
                input.documentoFiscalIdInicial()
        );

        return new ResultadoCriacao(regraSalva, lancamentos);
    }

    private RecorrenciaVigencia construirVigencia(
            Long recorrenciaId,
            String competenciaInicio,
            String descricao,
            BigDecimal valorMensal,
            Conta conta,
            Categoria categoria,
            Subcategoria subcategoria,
            String observacoes,
            Integer diaVencimento) {
        RecorrenciaVigencia vigencia = new RecorrenciaVigencia();
        vigencia.setRecorrenciaId(recorrenciaId);
        vigencia.setCompetenciaInicio(competenciaInicio);
        vigencia.setDescricao(descricao);
        vigencia.setValorMensal(valorMensal);
        vigencia.setConta(conta);
        vigencia.setCategoria(categoria);
        vigencia.setSubcategoria(subcategoria);
        vigencia.setObservacoes(observacoes);
        vigencia.setDiaVencimento(diaVencimento);
        return vigencia;
    }

    private TipoLancamento validarTipoRecorrencia(TipoLancamento tipo) {
        if (tipo != TipoLancamento.DESPESA && tipo != TipoLancamento.RECEITA) {
            throw new RegraNegocioException(
                    "Lançamentos fixos mensais são permitidos apenas para os tipos DESPESA e RECEITA.");
        }
        return tipo;
    }

    private void validarDiaVencimento(Integer diaVencimento) {
        if (diaVencimento == null || diaVencimento < 1 || diaVencimento > 31) {
            throw new RegraNegocioException("O dia de vencimento deve estar entre 1 e 31.");
        }
    }

    private Conta obterContaAtiva(Long contaId) {
        Conta conta = contaRepository.findById(contaId)
                .orElseThrow(() -> new EntityNotFoundException("Conta não encontrada"));
        if (!conta.isAtivo()) {
            throw new RegraNegocioException("Não é possível vincular uma conta inativa à recorrência.");
        }
        return conta;
    }

    private Categoria obterCategoriaAtiva(Long categoriaId) {
        Categoria categoria = categoriaRepository.findById(categoriaId)
                .orElseThrow(() -> new EntityNotFoundException("Categoria não encontrada"));
        if (!categoria.isAtivo()) {
            throw new RegraNegocioException("Não é possível vincular uma categoria inativa à recorrência.");
        }
        return categoria;
    }

    private Subcategoria obterSubcategoriaAtiva(Long subcategoriaId, Long categoriaId) {
        if (subcategoriaId == null) {
            return null;
        }
        Subcategoria subcategoria = subcategoriaRepository.findById(subcategoriaId)
                .orElseThrow(() -> new EntityNotFoundException("Subcategoria não encontrada"));
        if (!subcategoria.isAtivo()) {
            throw new RegraNegocioException("Não é possível vincular uma subcategoria inativa à recorrência.");
        }
        if (!subcategoria.getCategoria().getId().equals(categoriaId)) {
            throw new RegraNegocioException("A Subcategoria informada não pertence à Categoria selecionada.");
        }
        return subcategoria;
    }

    private record CriacaoRecorrenciaInput(
            TipoLancamento tipo,
            String descricao,
            BigDecimal valorMensal,
            Conta conta,
            Categoria categoria,
            Subcategoria subcategoria,
            String observacoes,
            LocalDate primeiroVencimento,
            int diaVencimento,
            LocalDate dataLancamentoInicial,
            StatusLancamento statusInicial,
            LocalDate dataEfetivacaoInicial,
            BigDecimal valorInicial,
            BigDecimal valorOriginalInicial,
            TipoAjusteLancamento tipoAjusteInicial,
            BigDecimal valorAjusteInicial,
            Long documentoFiscalIdInicial
    ) {
    }

    private record ResultadoCriacao(
            Recorrencia regra,
            List<Lancamento> lancamentos
    ) {
    }
}
