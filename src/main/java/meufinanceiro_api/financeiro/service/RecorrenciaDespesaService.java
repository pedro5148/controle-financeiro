package meufinanceiro_api.financeiro.service;

import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.domain.RecorrenciaDespesa;
import meufinanceiro_api.financeiro.domain.RecorrenciaDespesaVigencia;
import meufinanceiro_api.financeiro.domain.Subcategoria;
import meufinanceiro_api.financeiro.dto.EncerrarRecorrenciaRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaResponseDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaUpdateDTO;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoAjusteLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.mapper.RecorrenciaDespesaMapper;
import meufinanceiro_api.financeiro.repository.CategoriaRepository;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaDespesaExcecaoRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaDespesaRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaDespesaVigenciaRepository;
import meufinanceiro_api.financeiro.repository.SubcategoriaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class RecorrenciaDespesaService {

    private final RecorrenciaDespesaRepository recorrenciaRepository;
    private final RecorrenciaDespesaVigenciaRepository vigenciaRepository;
    private final RecorrenciaDespesaExcecaoRepository excecaoRepository;
    private final LancamentoRepository lancamentoRepository;
    private final ContaRepository contaRepository;
    private final CategoriaRepository categoriaRepository;
    private final SubcategoriaRepository subcategoriaRepository;
    private final RecorrenciaDespesaMapper mapper;
    private final RecorrenciaDespesaGeradorService geradorService;

    @Transactional(readOnly = true)
    public List<RecorrenciaDespesaResponseDTO> listar(Boolean ativo) {
        List<RecorrenciaDespesa> regras = (ativo == null)
                ? recorrenciaRepository.findAllByOrderByAtivoDescDescricaoAscIdAsc()
                : recorrenciaRepository.findByAtivoOrderByDescricaoAscIdAsc(ativo);
        return regras.stream().map(mapper::toResponseDTO).toList();
    }

    @Transactional(readOnly = true)
    public RecorrenciaDespesaResponseDTO buscarPorId(Long id) {
        RecorrenciaDespesa regra = recorrenciaRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Recorrência de despesa não encontrada."));
        return mapper.toResponseDTO(regra);
    }

    @Transactional
    public RecorrenciaDespesaResponseDTO criar(RecorrenciaDespesaRequestDTO dto) {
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
            conta.debitar(resultado.lancamentos().get(0).getValor());
        }

        return mapper.toResponseDTO(resultado.regra());
    }

    @Transactional
    public List<Lancamento> criarApartirDeLancamento(Lancamento lancamentoBase, LancamentoRequestDTO dto) {
        if (lancamentoBase.getTipo() != TipoLancamento.DESPESA) {
            throw new RegraNegocioException("Despesas fixas mensais são permitidas apenas para lançamentos do tipo DESPESA.");
        }
        if (dto.cartaoCreditoId() != null) {
            throw new RegraNegocioException("Despesas fixas mensais não são suportadas no cartão de crédito.");
        }
        if (dto.quantidadeParcelas() != null || dto.tipoValorParcelamento() != null) {
            throw new RegraNegocioException("Despesas fixas mensais não podem informar quantidade de parcelas nem tipo de valor de parcelamento.");
        }

        BigDecimal valorMensal = LancamentoAjusteCalculator.validarENormalizarValor(
                lancamentoBase.getValorOriginal() != null ? lancamentoBase.getValorOriginal() : lancamentoBase.getValor());

        ResultadoCriacao resultado = criarRegraELancamentosIniciais(new CriacaoRecorrenciaInput(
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
    public RecorrenciaDespesaResponseDTO atualizarAPartirDeCompetencia(Long id, RecorrenciaDespesaUpdateDTO dto) {
        RecorrenciaDespesa regra = recorrenciaRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Recorrência de despesa não encontrada."));

        YearMonth competenciaInicio = RecorrenciaDespesa.parseCompetencia(dto.competenciaInicio());
        if (competenciaInicio.isBefore(regra.getCompetenciaInicial())) {
            throw new RegraNegocioException(
                    "A competência de início da alteração não pode ser anterior ao primeiro vencimento da recorrência.");
        }
        if (regra.getCompetenciaEncerramento() != null) {
            YearMonth encerramento = RecorrenciaDespesa.parseCompetencia(regra.getCompetenciaEncerramento());
            if (!competenciaInicio.isBefore(encerramento)) {
                throw new RegraNegocioException(
                        "Não é possível alterar a recorrência a partir de uma competência igual ou posterior ao encerramento.");
            }
        }

        String competenciaInicioStr = RecorrenciaDespesa.formatarCompetencia(competenciaInicio);
        BigDecimal valorMensal = LancamentoAjusteCalculator.validarENormalizarValor(dto.valorMensal());
        validarDiaVencimento(dto.diaVencimento());

        Conta conta = obterContaAtiva(dto.contaId());
        Categoria categoria = obterCategoriaAtiva(dto.categoriaId());
        Subcategoria subcategoria = obterSubcategoriaAtiva(dto.subcategoriaId(), categoria.getId());

        // Garante que existe vigência inicial preservando os dados anteriores antes de registrar uma alteração futura
        String competenciaInicialStr = RecorrenciaDespesa.formatarCompetencia(regra.getCompetenciaInicial());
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
        RecorrenciaDespesaVigencia vigencia = vigenciaRepository
                .findByRecorrenciaIdAndCompetenciaInicio(regra.getId(), competenciaInicioStr)
                .orElseGet(() -> {
                    RecorrenciaDespesaVigencia nova = new RecorrenciaDespesaVigencia();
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
        RecorrenciaDespesa regraSalva = recorrenciaRepository.saveAndFlush(regra);

        List<Lancamento> pendentes = lancamentoRepository
                .findByRecorrenciaIdAndStatusAndCompetenciaMensalGreaterThanEqualOrderByCompetenciaMensalAsc(
                        regraSalva.getId(),
                        StatusLancamento.PENDENTE,
                        competenciaInicioStr
                );

        for (Lancamento pendente : pendentes) {
            YearMonth competenciaOcorrencia = RecorrenciaDespesa.parseCompetencia(pendente.getCompetenciaMensal());
            LocalDate novoVencimento = RecorrenciaDespesa.calcularDataVencimento(competenciaOcorrencia, dto.diaVencimento());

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
        }

        if (!pendentes.isEmpty()) {
            lancamentoRepository.saveAll(pendentes);
            lancamentoRepository.flush();
        }

        return mapper.toResponseDTO(regraSalva);
    }

    @Transactional
    public RecorrenciaDespesaResponseDTO encerrar(Long id, EncerrarRecorrenciaRequestDTO dto) {
        RecorrenciaDespesa regra = recorrenciaRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Recorrência de despesa não encontrada."));

        YearMonth competenciaEncerramento = RecorrenciaDespesa.parseCompetencia(dto.competenciaInicio());
        String competenciaEncerramentoStr = RecorrenciaDespesa.formatarCompetencia(competenciaEncerramento);

        YearMonth ultimoPermitido = competenciaEncerramento.minusMonths(1);
        YearMonth limiteJanelaAtual = geradorService.calcularCompetenciaLimiteJanela(regra);

        regra.setCompetenciaEncerramento(competenciaEncerramentoStr);
        // Mantém a regra ativa se ainda houver meses anteriores ao encerramento fora da janela atual
        regra.setAtivo(ultimoPermitido.isAfter(limiteJanelaAtual));
        RecorrenciaDespesa regraSalva = recorrenciaRepository.saveAndFlush(regra);

        vigenciaRepository.deleteByRecorrenciaIdAndCompetenciaInicioGreaterThan(
                regraSalva.getId(),
                RecorrenciaDespesa.formatarCompetencia(ultimoPermitido));

        boolean cancelarPendentes = dto.cancelarPendentes() == null || dto.cancelarPendentes();
        if (cancelarPendentes) {
            List<Lancamento> pendentes = lancamentoRepository
                    .findByRecorrenciaIdAndStatusAndCompetenciaMensalGreaterThanEqualOrderByCompetenciaMensalAsc(
                            regraSalva.getId(),
                            StatusLancamento.PENDENTE,
                            competenciaEncerramentoStr
                    );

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
        String competenciaNormalizada = RecorrenciaDespesa.formatarCompetencia(
                RecorrenciaDespesa.parseCompetencia(competenciaMensal));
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

        RecorrenciaDespesa regra = new RecorrenciaDespesa();
        regra.setDescricao(input.descricao());
        regra.setValorMensal(valorMensal);
        regra.setConta(input.conta());
        regra.setCategoria(input.categoria());
        regra.setSubcategoria(input.subcategoria());
        regra.setObservacoes(input.observacoes());
        regra.setPrimeiroVencimento(input.primeiroVencimento());
        regra.setDiaVencimento(input.diaVencimento());
        regra.setAtivo(true);

        RecorrenciaDespesa regraSalva = recorrenciaRepository.saveAndFlush(regra);

        String competenciaInicialStr = RecorrenciaDespesa.formatarCompetencia(regraSalva.getCompetenciaInicial());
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

    private RecorrenciaDespesaVigencia construirVigencia(
            Long recorrenciaId,
            String competenciaInicio,
            String descricao,
            BigDecimal valorMensal,
            Conta conta,
            Categoria categoria,
            Subcategoria subcategoria,
            String observacoes,
            Integer diaVencimento) {
        RecorrenciaDespesaVigencia vigencia = new RecorrenciaDespesaVigencia();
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
            RecorrenciaDespesa regra,
            List<Lancamento> lancamentos
    ) {
    }
}
