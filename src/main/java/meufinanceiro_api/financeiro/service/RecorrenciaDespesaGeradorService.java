package meufinanceiro_api.financeiro.service;

import lombok.RequiredArgsConstructor;
import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.domain.RecorrenciaDespesa;
import meufinanceiro_api.financeiro.domain.RecorrenciaDespesaVigencia;
import meufinanceiro_api.financeiro.domain.Subcategoria;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoAjusteLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.enums.TipoRecorrencia;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaDespesaExcecaoRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaDespesaRepository;
import meufinanceiro_api.financeiro.repository.RecorrenciaDespesaVigenciaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RecorrenciaDespesaGeradorService {

    public static final int JANELA_PLANEJAMENTO_MESES = 12;

    private final RecorrenciaDespesaRepository recorrenciaRepository;
    private final RecorrenciaDespesaVigenciaRepository vigenciaRepository;
    private final RecorrenciaDespesaExcecaoRepository excecaoRepository;
    private final LancamentoRepository lancamentoRepository;
    private final Clock clock;

    public YearMonth calcularCompetenciaAtual() {
        return YearMonth.now(clock);
    }

    public YearMonth calcularCompetenciaLimiteJanela(RecorrenciaDespesa regra) {
        YearMonth inicio = regra.getCompetenciaInicial();
        YearMonth competenciaAtual = YearMonth.now(clock);
        YearMonth referencia = competenciaAtual.isAfter(inicio) ? competenciaAtual : inicio;
        return referencia.plusMonths(JANELA_PLANEJAMENTO_MESES - 1L);
    }

    public YearMonth calcularCompetenciaLimiteEfetivo(RecorrenciaDespesa regra) {
        YearMonth limiteJanela = calcularCompetenciaLimiteJanela(regra);
        if (regra.getCompetenciaEncerramento() != null) {
            YearMonth ultimoPermitido = RecorrenciaDespesa
                    .parseCompetencia(regra.getCompetenciaEncerramento())
                    .minusMonths(1);
            if (ultimoPermitido.isBefore(limiteJanela)) {
                return ultimoPermitido;
            }
        }
        return limiteJanela;
    }

    @Transactional
    public List<Lancamento> gerarLancamentosIniciais(
            RecorrenciaDespesa regra,
            LocalDate dataLancamentoInicial,
            StatusLancamento statusInicial,
            LocalDate dataEfetivacaoInicial,
            BigDecimal valorInicial,
            BigDecimal valorOriginalInicial,
            TipoAjusteLancamento tipoAjusteInicial,
            BigDecimal valorAjusteInicial,
            Long documentoFiscalIdInicial) {

        YearMonth inicio = regra.getCompetenciaInicial();
        YearMonth limite = calcularCompetenciaLimiteEfetivo(regra);

        List<Lancamento> gerados = new ArrayList<>();
        for (YearMonth competencia = inicio; !competencia.isAfter(limite); competencia = competencia.plusMonths(1)) {
            boolean primeiroMes = competencia.equals(inicio);
            Lancamento ocorrencia;

            if (primeiroMes) {
                LocalDate dataLanc = dataLancamentoInicial != null
                        ? dataLancamentoInicial
                        : regra.getPrimeiroVencimento();
                StatusLancamento status = statusInicial != null ? statusInicial : StatusLancamento.PENDENTE;
                LocalDate dataEfet = (status == StatusLancamento.EFETIVADO)
                        ? (dataEfetivacaoInicial != null ? dataEfetivacaoInicial : dataLanc)
                        : null;

                BigDecimal valorFinal = valorInicial != null ? valorInicial : regra.getValorMensal();
                BigDecimal valorOriginal = valorOriginalInicial != null ? valorOriginalInicial : valorFinal;
                TipoAjusteLancamento tipoAjuste = tipoAjusteInicial != null
                        ? tipoAjusteInicial
                        : TipoAjusteLancamento.NENHUM;
                BigDecimal valorAjuste = valorAjusteInicial != null
                        ? valorAjusteInicial
                        : LancamentoAjusteCalculator.ZERO_MONETARIO;

                ocorrencia = construirOcorrencia(
                        regra,
                        competencia,
                        dataLanc,
                        regra.getPrimeiroVencimento(),
                        status,
                        dataEfet,
                        valorFinal,
                        valorOriginal,
                        tipoAjuste,
                        valorAjuste,
                        documentoFiscalIdInicial
                );
            } else {
                LocalDate dataVencimento = regra.calcularDataVencimento(competencia);
                ocorrencia = construirOcorrencia(
                        regra,
                        competencia,
                        dataVencimento,
                        dataVencimento,
                        StatusLancamento.PENDENTE,
                        null,
                        regra.getValorMensal(),
                        regra.getValorMensal(),
                        TipoAjusteLancamento.NENHUM,
                        LancamentoAjusteCalculator.ZERO_MONETARIO,
                        null
                );
            }

            gerados.add(lancamentoRepository.save(ocorrencia));
        }

        lancamentoRepository.flush();
        return gerados;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int renovarJanelaDaRegra(Long recorrenciaId) {
        RecorrenciaDespesa regra = recorrenciaRepository.findByIdForUpdate(recorrenciaId).orElse(null);
        if (regra == null || !regra.isAtivo()) {
            return 0;
        }

        YearMonth inicio = regra.getCompetenciaInicial();
        YearMonth limiteJanela = calcularCompetenciaLimiteJanela(regra);
        YearMonth limiteEfetivo = calcularCompetenciaLimiteEfetivo(regra);

        List<RecorrenciaDespesaVigencia> vigencias =
                vigenciaRepository.findByRecorrenciaIdOrderByCompetenciaInicioAsc(regra.getId());
        Set<String> competenciasExistentes = new HashSet<>(
                lancamentoRepository.findCompetenciasByRecorrenciaId(regra.getId()));
        Set<String> competenciasExcluidas = new HashSet<>(
                excecaoRepository.findCompetenciasByRecorrenciaId(regra.getId()));

        int quantidadeGerada = 0;
        for (YearMonth competencia = inicio; !competencia.isAfter(limiteEfetivo); competencia = competencia.plusMonths(1)) {
            String competenciaStr = RecorrenciaDespesa.formatarCompetencia(competencia);
            if (competenciasExistentes.contains(competenciaStr)
                    || competenciasExcluidas.contains(competenciaStr)) {
                continue;
            }

            DadosVigencia dados = resolverDadosParaCompetencia(regra, vigencias, competenciaStr);
            LocalDate dataVencimento = RecorrenciaDespesa.calcularDataVencimento(competencia, dados.diaVencimento());
            Long subcategoriaId = dados.subcategoria() != null ? dados.subcategoria().getId() : null;

            int inseridos = lancamentoRepository.inserirOcorrenciaFixaSeNaoExistir(
                    dados.descricao(),
                    dados.valorMensal(),
                    dados.conta().getId(),
                    dados.categoria().getId(),
                    subcategoriaId,
                    dataVencimento,
                    dataVencimento,
                    dados.observacoes(),
                    regra.getId(),
                    competenciaStr
            );

            if (inseridos > 0) {
                competenciasExistentes.add(competenciaStr);
                quantidadeGerada += inseridos;
            }
        }

        boolean regraAlterada = sincronizarSnapshotComVigenciaAtual(regra, vigencias);
        if (regra.getCompetenciaEncerramento() != null) {
            YearMonth ultimoPermitido = RecorrenciaDespesa
                    .parseCompetencia(regra.getCompetenciaEncerramento())
                    .minusMonths(1);
            if (!limiteJanela.isBefore(ultimoPermitido)) {
                regra.setAtivo(false);
                regraAlterada = true;
            }
        }

        if (regraAlterada) {
            recorrenciaRepository.save(regra);
        }

        return quantidadeGerada;
    }

    private DadosVigencia resolverDadosParaCompetencia(
            RecorrenciaDespesa regra,
            List<RecorrenciaDespesaVigencia> vigencias,
            String competenciaStr) {
        RecorrenciaDespesaVigencia vigente = null;
        for (RecorrenciaDespesaVigencia v : vigencias) {
            if (v.getCompetenciaInicio().compareTo(competenciaStr) <= 0) {
                vigente = v;
            } else {
                break;
            }
        }

        if (vigente != null) {
            return new DadosVigencia(
                    vigente.getDescricao(),
                    vigente.getValorMensal(),
                    vigente.getConta(),
                    vigente.getCategoria(),
                    vigente.getSubcategoria(),
                    vigente.getObservacoes(),
                    vigente.getDiaVencimento()
            );
        }

        return new DadosVigencia(
                regra.getDescricao(),
                regra.getValorMensal(),
                regra.getConta(),
                regra.getCategoria(),
                regra.getSubcategoria(),
                regra.getObservacoes(),
                regra.getDiaVencimento()
        );
    }

    private boolean sincronizarSnapshotComVigenciaAtual(
            RecorrenciaDespesa regra,
            List<RecorrenciaDespesaVigencia> vigencias) {
        if (vigencias.isEmpty()) {
            return false;
        }
        String competenciaAtualStr = RecorrenciaDespesa.formatarCompetencia(calcularCompetenciaAtual());
        DadosVigencia vigenteAgora = resolverDadosParaCompetencia(regra, vigencias, competenciaAtualStr);

        boolean mudou = !Objects.equals(regra.getDescricao(), vigenteAgora.descricao())
                || regra.getValorMensal().compareTo(vigenteAgora.valorMensal()) != 0
                || !Objects.equals(regra.getConta().getId(), vigenteAgora.conta().getId())
                || !Objects.equals(regra.getCategoria().getId(), vigenteAgora.categoria().getId())
                || !Objects.equals(
                        regra.getSubcategoria() != null ? regra.getSubcategoria().getId() : null,
                        vigenteAgora.subcategoria() != null ? vigenteAgora.subcategoria().getId() : null)
                || !Objects.equals(regra.getObservacoes(), vigenteAgora.observacoes())
                || !Objects.equals(regra.getDiaVencimento(), vigenteAgora.diaVencimento());

        if (mudou) {
            regra.setDescricao(vigenteAgora.descricao());
            regra.setValorMensal(vigenteAgora.valorMensal());
            regra.setConta(vigenteAgora.conta());
            regra.setCategoria(vigenteAgora.categoria());
            regra.setSubcategoria(vigenteAgora.subcategoria());
            regra.setObservacoes(vigenteAgora.observacoes());
            regra.setDiaVencimento(vigenteAgora.diaVencimento());
        }
        return mudou;
    }

    private Lancamento construirOcorrencia(
            RecorrenciaDespesa regra,
            YearMonth competencia,
            LocalDate dataLancamento,
            LocalDate dataVencimento,
            StatusLancamento status,
            LocalDate dataEfetivacao,
            BigDecimal valor,
            BigDecimal valorOriginal,
            TipoAjusteLancamento tipoAjuste,
            BigDecimal valorAjuste,
            Long documentoFiscalId) {

        Lancamento lancamento = new Lancamento();
        lancamento.setTipo(TipoLancamento.DESPESA);
        lancamento.setDescricao(regra.getDescricao());
        lancamento.setValor(valor);
        lancamento.setValorOriginal(valorOriginal);
        lancamento.setTipoAjuste(tipoAjuste);
        lancamento.setValorAjuste(valorAjuste);
        lancamento.setConta(regra.getConta());
        lancamento.setContaDestino(null);
        lancamento.setCategoria(regra.getCategoria());
        lancamento.setSubcategoria(regra.getSubcategoria());
        lancamento.setDataLancamento(dataLancamento);
        lancamento.setDataVencimento(dataVencimento);
        lancamento.setDataEfetivacao(dataEfetivacao);
        lancamento.setStatus(status);
        lancamento.setObservacoes(regra.getObservacoes());
        lancamento.setTipoRecorrencia(TipoRecorrencia.FIXO_MENSAL);
        lancamento.setParcelaAtual(null);
        lancamento.setTotalParcelas(null);
        lancamento.setGrupoParcelamentoId(null);
        lancamento.setRecorrenciaId(regra.getId());
        lancamento.setCompetenciaMensal(RecorrenciaDespesa.formatarCompetencia(competencia));
        lancamento.setCartaoCreditoId(null);
        lancamento.setFaturaId(null);
        lancamento.setPagamentoFaturaId(null);
        lancamento.setDocumentoFiscalId(documentoFiscalId);
        return lancamento;
    }

    private record DadosVigencia(
            String descricao,
            BigDecimal valorMensal,
            Conta conta,
            Categoria categoria,
            Subcategoria subcategoria,
            String observacoes,
            Integer diaVencimento
    ) {
    }
}
