package meufinanceiro_api.financeiro.service;

import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import meufinanceiro_api.financeiro.domain.Categoria;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.domain.Subcategoria;
import meufinanceiro_api.financeiro.dto.LancamentoResponseDTO;
import meufinanceiro_api.financeiro.enums.CategoriaSistema;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.enums.TipoRecorrencia;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.mapper.LancamentoMapper;
import meufinanceiro_api.financeiro.repository.CategoriaRepository;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.SubcategoriaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Porta de serviços do bounded context Financeiro exposta para o módulo Faturamento,
 * evitando acesso direto a repositórios de financeiro e preservando o grafo acíclico entre serviços.
 */
@Service
@RequiredArgsConstructor
public class FinanceiroFaturamentoService {

    private final ContaRepository contaRepository;
    private final CategoriaRepository categoriaRepository;
    private final SubcategoriaRepository subcategoriaRepository;
    private final LancamentoRepository lancamentoRepository;
    private final CategoriaService categoriaService;
    private final LancamentoMapper lancamentoMapper;

    @Transactional(readOnly = true)
    public void validarContaPadraoAtiva(Long contaPadraoId) {
        Conta conta = contaRepository.findById(contaPadraoId)
                .orElseThrow(() -> new EntityNotFoundException("Conta padrão não encontrada."));
        if (!conta.isAtivo()) {
            throw new RegraNegocioException("A conta padrão do cartão de crédito deve estar ativa.");
        }
    }

    @Transactional(readOnly = true)
    public boolean existeLancamentoParaCartao(Long cartaoCreditoId) {
        return lancamentoRepository.existsByCartaoCreditoId(cartaoCreditoId);
    }

    @Transactional(readOnly = true)
    public Map<Long, String> mapearNomesContas(Collection<Long> contaIds) {
        if (contaIds == null || contaIds.isEmpty()) {
            return Map.of();
        }
        return contaRepository.findAllById(contaIds)
                .stream()
                .collect(Collectors.toMap(Conta::getId, Conta::getNome, (a, b) -> a));
    }

    @Transactional(readOnly = true)
    public String obterNomeConta(Long contaId) {
        if (contaId == null) {
            return null;
        }
        return contaRepository.findById(contaId)
                .map(Conta::getNome)
                .orElse(null);
    }

    @Transactional
    public Conta debitarContaAtivaParaPagamento(Long contaId, BigDecimal valor) {
        Conta conta = contaRepository.findByIdForUpdate(contaId)
                .orElseThrow(() -> new EntityNotFoundException("Conta bancária para pagamento não encontrada."));
        if (!conta.isAtivo()) {
            throw new RegraNegocioException("Não é possível realizar o pagamento da fatura utilizando uma conta inativa.");
        }
        conta.debitar(valor);
        return contaRepository.save(conta);
    }

    @Transactional
    public Conta creditarContaPorEstornoPagamento(Long contaId, BigDecimal valor) {
        Conta conta = contaRepository.findByIdForUpdate(contaId)
                .orElseThrow(() -> new EntityNotFoundException("Conta bancária do pagamento não encontrada."));
        conta.creditar(valor);
        return contaRepository.save(conta);
    }

    @Transactional
    public Conta ajustarSaldosContasParaCorrecao(
            Long contaAnteriorId,
            Long contaNovaId,
            BigDecimal valorAnterior,
            BigDecimal valorNovo) {

        if (contaAnteriorId.equals(contaNovaId)) {
            Conta conta = contaRepository.findByIdForUpdate(contaAnteriorId)
                    .orElseThrow(() -> new EntityNotFoundException("Conta bancária do pagamento não encontrada."));

            BigDecimal diferenca = valorNovo.subtract(valorAnterior);
            if (diferenca.compareTo(BigDecimal.ZERO) > 0) {
                conta.debitar(diferenca);
            } else if (diferenca.compareTo(BigDecimal.ZERO) < 0) {
                conta.creditar(diferenca.abs());
            }
            return contaRepository.save(conta);
        }

        // Adquire locks em ordem crescente de ID para evitar deadlocks entre transações concorrentes
        Long primeiroId = Math.min(contaAnteriorId, contaNovaId);
        Long segundoId = Math.max(contaAnteriorId, contaNovaId);

        Conta primeiraConta = contaRepository.findByIdForUpdate(primeiroId)
                .orElseThrow(() -> new EntityNotFoundException("Conta bancária não encontrada."));
        Conta segundaConta = contaRepository.findByIdForUpdate(segundoId)
                .orElseThrow(() -> new EntityNotFoundException("Conta bancária não encontrada."));

        Conta contaAnterior = contaAnteriorId.equals(primeiroId) ? primeiraConta : segundaConta;
        Conta contaNova = contaNovaId.equals(primeiroId) ? primeiraConta : segundaConta;

        if (!contaNova.isAtivo()) {
            throw new RegraNegocioException(
                    "Não é possível corrigir o pagamento utilizando uma conta inativa.");
        }

        contaAnterior.creditar(valorAnterior);
        contaNova.debitar(valorNovo);

        contaRepository.save(contaAnterior);
        return contaRepository.save(contaNova);
    }

    @Transactional
    public void registrarLancamentoPagamentoFatura(
            Long pagamentoFaturaId,
            Conta conta,
            BigDecimal valor,
            LocalDate dataPagamento,
            String descricao,
            String observacoes) {

        Categoria categoria = categoriaService.obterOuCriarCategoriaSistema(CategoriaSistema.PAGAMENTO_FATURA);

        Lancamento lancamento = new Lancamento();
        lancamento.setTipo(TipoLancamento.DESPESA);
        lancamento.setDescricao(descricao);
        lancamento.setValor(valor);
        lancamento.setConta(conta);
        lancamento.setCategoria(categoria);
        lancamento.setDataLancamento(dataPagamento);
        lancamento.setDataVencimento(dataPagamento);
        lancamento.setDataEfetivacao(dataPagamento);
        lancamento.setStatus(StatusLancamento.EFETIVADO);
        lancamento.setTipoRecorrencia(TipoRecorrencia.NENHUMA);
        lancamento.setParcelaAtual(1);
        lancamento.setTotalParcelas(1);
        lancamento.setObservacoes(observacoes);
        lancamento.setPagamentoFaturaId(pagamentoFaturaId);

        lancamentoRepository.save(lancamento);
    }

    @Transactional
    public void removerLancamentoPagamentoFatura(Long pagamentoFaturaId) {
        lancamentoRepository.deleteByPagamentoFaturaId(pagamentoFaturaId);
    }

    @Transactional
    public void atualizarLancamentoPagamentoFatura(
            Long pagamentoFaturaId,
            Conta conta,
            BigDecimal novoValor,
            LocalDate novaDataPagamento,
            String novaDescricao,
            String observacoes) {

        lancamentoRepository.findByPagamentoFaturaId(pagamentoFaturaId).ifPresent(lancamentoPagamento -> {
            lancamentoPagamento.setValor(novoValor);
            lancamentoPagamento.setConta(conta);
            lancamentoPagamento.setDataLancamento(novaDataPagamento);
            lancamentoPagamento.setDataVencimento(novaDataPagamento);
            lancamentoPagamento.setDataEfetivacao(novaDataPagamento);
            lancamentoPagamento.setDescricao(novaDescricao);
            lancamentoPagamento.setObservacoes(observacoes);
            lancamentoRepository.save(lancamentoPagamento);
        });
    }

    @Transactional
    public Lancamento criarDespesaEsquecidaNaFatura(
            Long cartaoCreditoId,
            Long faturaId,
            LocalDate dataVencimentoFatura,
            String descricao,
            BigDecimal valorValidado,
            LocalDate dataLancamento,
            Long categoriaId,
            Long subcategoriaId,
            String observacoes,
            Long documentoFiscalId) {

        Categoria categoria = categoriaRepository.findById(categoriaId)
                .orElseThrow(() -> new EntityNotFoundException("Categoria não encontrada."));
        if (!categoria.isAtivo()) {
            throw new RegraNegocioException("Não é possível realizar lançamentos em uma categoria inativa.");
        }

        Subcategoria subcategoria = null;
        if (subcategoriaId != null) {
            subcategoria = subcategoriaRepository.findById(subcategoriaId)
                    .orElseThrow(() -> new EntityNotFoundException("Subcategoria não encontrada."));
            if (!subcategoria.isAtivo()) {
                throw new RegraNegocioException("Não é possível realizar lançamentos em uma subcategoria inativa.");
            }
            if (!subcategoria.getCategoria().getId().equals(categoria.getId())) {
                throw new RegraNegocioException("A Subcategoria informada não pertence à Categoria selecionada.");
            }
        }

        Lancamento lancamento = new Lancamento();
        lancamento.setTipo(TipoLancamento.DESPESA);
        lancamento.setDescricao(descricao.trim());
        lancamento.setValor(valorValidado);
        lancamento.setConta(null);
        lancamento.setContaDestino(null);
        lancamento.setCategoria(categoria);
        lancamento.setSubcategoria(subcategoria);
        lancamento.setDataLancamento(dataLancamento);
        lancamento.setDataVencimento(dataVencimentoFatura);
        lancamento.setDataEfetivacao(null);
        lancamento.setStatus(StatusLancamento.PENDENTE);
        lancamento.setObservacoes(observacoes);
        lancamento.setTipoRecorrencia(TipoRecorrencia.NENHUMA);
        lancamento.setParcelaAtual(1);
        lancamento.setTotalParcelas(1);
        lancamento.setGrupoParcelamentoId(null);
        lancamento.setCartaoCreditoId(cartaoCreditoId);
        lancamento.setFaturaId(faturaId);
        lancamento.setDocumentoFiscalId(documentoFiscalId);
        lancamento.setPagamentoFaturaId(null);

        return lancamentoRepository.saveAndFlush(lancamento);
    }

    @Transactional(readOnly = true)
    public BigDecimal somarValorLancamentosPorFatura(Long faturaId) {
        BigDecimal total = lancamentoRepository.somarValorPorFaturaId(faturaId);
        return total != null ? total : BigDecimal.ZERO;
    }

    @Transactional
    public void atualizarStatusLancamentosDaFatura(Long faturaId, StatusLancamento novoStatus, LocalDate dataEfetivacao) {
        List<Lancamento> lancamentos = lancamentoRepository.findAllByFaturaId(faturaId);
        if (!lancamentos.isEmpty()) {
            for (Lancamento lancamento : lancamentos) {
                lancamento.setStatus(novoStatus);
                lancamento.setDataEfetivacao(dataEfetivacao);
            }
            lancamentoRepository.saveAll(lancamentos);
        }
    }

    @Transactional
    public void atualizarDataVencimentoLancamentosDaFatura(Long faturaId, LocalDate novaDataVencimento) {
        lancamentoRepository.atualizarDataVencimentoPorFaturaId(faturaId, novaDataVencimento);
    }

    public LancamentoResponseDTO mapearLancamento(Lancamento lancamento) {
        return lancamentoMapper.toResponseDTO(lancamento);
    }
}
