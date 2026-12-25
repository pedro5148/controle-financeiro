package meufinanceiro_api.faturamento.service;

import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import meufinanceiro_api.faturamento.domain.CartaoCredito;
import meufinanceiro_api.faturamento.domain.Fatura;
import meufinanceiro_api.faturamento.domain.PagamentoFatura;
import meufinanceiro_api.faturamento.dto.FaturaResponseDTO;
import meufinanceiro_api.faturamento.dto.PagamentoFaturaRequestDTO;
import meufinanceiro_api.faturamento.dto.PagamentoFaturaResponseDTO;
import meufinanceiro_api.faturamento.enums.StatusFatura;
import meufinanceiro_api.faturamento.mapper.FaturaMapper;
import meufinanceiro_api.faturamento.mapper.PagamentoFaturaMapper;
import meufinanceiro_api.faturamento.repository.FaturaRepository;
import meufinanceiro_api.faturamento.repository.PagamentoFaturaRepository;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.service.FinanceiroFaturamentoService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class FaturaService {

    private final FaturaRepository faturaRepository;
    private final PagamentoFaturaRepository pagamentoFaturaRepository;
    private final FinanceiroFaturamentoService financeiroFaturamentoService;
    private final FaturaMapper faturaMapper;
    private final PagamentoFaturaMapper pagamentoFaturaMapper;

    @Transactional(readOnly = true)
    public List<FaturaResponseDTO> listar(Long cartaoCreditoId, String mesAno, StatusFatura status) {
        String mesAnoFiltro = null;
        if (mesAno != null && !mesAno.isBlank()) {
            mesAnoFiltro = mesAno.trim();
            try {
                CartaoCredito.parseMesAno(mesAnoFiltro);
            } catch (DateTimeParseException ex) {
                throw new RegraNegocioException(
                        "O parâmetro 'mesAno' deve estar no formato MM/yyyy (ex: 12/2026).");
            }
        }
        return faturaRepository.listarComFiltros(cartaoCreditoId, mesAnoFiltro, status)
                .stream()
                .map(faturaMapper::toResponseDTO)
                .toList();
    }

    @Transactional
    public int atualizarFaturasVencidas() {
        return atualizarFaturasVencidas(LocalDate.now());
    }

    @Transactional
    public int atualizarFaturasVencidas(LocalDate dataReferencia) {
        LocalDate referencia = (dataReferencia != null) ? dataReferencia : LocalDate.now();
        return faturaRepository.marcarFaturasFechadasVencidas(referencia);
    }

    @Transactional(readOnly = true)
    public FaturaResponseDTO buscarPorId(Long id) {
        Fatura fatura = buscarEntidadePorId(id);
        return faturaMapper.toResponseDTO(fatura);
    }

    @Transactional(readOnly = true)
    public Fatura buscarEntidadePorId(Long id) {
        return faturaRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Fatura não encontrada."));
    }

    @Transactional(readOnly = true)
    public Map<Long, Fatura> buscarEntidadesPorIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        return faturaRepository.findAllByIdIn(ids)
                .stream()
                .collect(Collectors.toMap(Fatura::getId, Function.identity(), (a, b) -> a));
    }

    @Transactional
    public Fatura obterOuCriarFaturaAbertaParaCompra(CartaoCredito cartao, LocalDate dataCompra, int offsetMeses) {
        YearMonth competenciaBase = avancarAtePrimeiraCompetenciaAberta(cartao, cartao.calcularCompetenciaFatura(dataCompra));
        YearMonth competenciaAlvo = competenciaBase.plusMonths(offsetMeses);
        return obterOuCriarProximaFaturaAbertaAPartirDe(cartao, competenciaAlvo);
    }

    @Transactional
    public List<Fatura> obterOuCriarFaturasAbertasParaParcelamento(
            CartaoCredito cartao,
            LocalDate dataCompra,
            int quantidadeParcelas) {
        YearMonth proximaCompetencia = avancarAtePrimeiraCompetenciaAberta(
                cartao,
                cartao.calcularCompetenciaFatura(dataCompra)
        );

        List<Fatura> faturas = new ArrayList<>(quantidadeParcelas);
        for (int i = 0; i < quantidadeParcelas; i++) {
            Fatura faturaParcela = obterOuCriarProximaFaturaAbertaAPartirDe(cartao, proximaCompetencia);
            faturas.add(faturaParcela);
            // Garante que a parcela seguinte nunca colida na mesma competência, mesmo se houver faturas intermediárias fechadas
            proximaCompetencia = CartaoCredito.parseMesAno(faturaParcela.getMesAno()).plusMonths(1);
        }
        return faturas;
    }

    @Transactional
    public Fatura obterOuCriarFaturaAbertaNaCompetenciaDaCompra(CartaoCredito cartao, LocalDate dataCompra) {
        YearMonth competencia = cartao.calcularCompetenciaFatura(dataCompra);
        String mesAno = CartaoCredito.formatarMesAno(competencia);

        Optional<Fatura> faturaExistente = faturaRepository.findByCartaoIdAndMesAno(cartao.getId(), mesAno);
        if (faturaExistente.isPresent()) {
            Fatura fatura = faturaExistente.get();
            fatura.validarAbertaParaMovimentacao();
            return fatura;
        }

        return criarNovaFatura(cartao, competencia, mesAno);
    }

    @Transactional
    public Fatura adicionarValorNaFatura(Long faturaId, BigDecimal valor) {
        Fatura fatura = buscarEntidadePorId(faturaId);
        fatura.adicionarValor(valor);
        return faturaRepository.saveAndFlush(fatura);
    }

    @Transactional
    public Fatura removerValorDaFatura(Long faturaId, BigDecimal valor) {
        Fatura fatura = buscarEntidadePorId(faturaId);
        fatura.removerValor(valor);
        return faturaRepository.saveAndFlush(fatura);
    }

    @Transactional
    public void aplicarDeltasNasFaturas(Map<Long, BigDecimal> deltasPorFaturaId) {
        if (deltasPorFaturaId == null || deltasPorFaturaId.isEmpty()) {
            return;
        }

        List<Long> idsComDelta = deltasPorFaturaId.entrySet().stream()
                .filter(e -> e.getKey() != null && e.getValue() != null && e.getValue().compareTo(BigDecimal.ZERO) != 0)
                .map(Map.Entry::getKey)
                .toList();

        if (idsComDelta.isEmpty()) {
            return;
        }

        Map<Long, Fatura> faturasPorId = buscarEntidadesPorIds(idsComDelta);
        List<Fatura> alteradas = new ArrayList<>(idsComDelta.size());

        for (Long faturaId : idsComDelta) {
            Fatura fatura = faturasPorId.get(faturaId);
            if (fatura == null) {
                throw new EntityNotFoundException("Fatura não encontrada.");
            }
            BigDecimal delta = deltasPorFaturaId.get(faturaId);
            if (delta.compareTo(BigDecimal.ZERO) > 0) {
                fatura.adicionarValor(delta);
            } else if (delta.compareTo(BigDecimal.ZERO) < 0) {
                fatura.removerValor(delta.abs());
            }
            alteradas.add(fatura);
        }

        faturaRepository.saveAll(alteradas);
        faturaRepository.flush();
    }

    @Transactional
    public FaturaResponseDTO fecharFatura(Long id) {
        Fatura fatura = faturaRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new EntityNotFoundException("Fatura não encontrada."));
        fatura.fechar();

        if (fatura.getStatus() == StatusFatura.PAGA) {
            LocalDate dataEfetivacao = pagamentoFaturaRepository
                    .findFirstByFaturaIdOrderByDataPagamentoDescIdDesc(fatura.getId())
                    .map(PagamentoFatura::getDataPagamento)
                    .orElse(LocalDate.now());
            financeiroFaturamentoService.atualizarStatusLancamentosDaFatura(
                    fatura.getId(), StatusLancamento.EFETIVADO, dataEfetivacao);
        }

        return faturaMapper.toResponseDTO(faturaRepository.saveAndFlush(fatura));
    }

    @Transactional
    public FaturaResponseDTO reabrirFatura(Long id) {
        Fatura fatura = faturaRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new EntityNotFoundException("Fatura não encontrada."));
        fatura.reabrir();
        return faturaMapper.toResponseDTO(faturaRepository.saveAndFlush(fatura));
    }

    @Transactional
    public FaturaResponseDTO pagarFatura(Long id, PagamentoFaturaRequestDTO dto) {
        Fatura fatura = faturaRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new EntityNotFoundException("Fatura não encontrada."));

        BigDecimal valorPagamento = (dto != null && dto.valor() != null)
                ? validarENormalizarValorPagamento(dto.valor())
                : fatura.getSaldoRestante();

        LocalDate dataPagamento = (dto != null && dto.dataPagamento() != null)
                ? dto.dataPagamento()
                : LocalDate.now();

        Long contaId = (dto != null && dto.contaId() != null)
                ? dto.contaId()
                : fatura.getCartao().getContaPadraoId();

        fatura.registrarPagamento(valorPagamento);
        Conta conta = financeiroFaturamentoService.debitarContaAtivaParaPagamento(contaId, valorPagamento);

        PagamentoFatura pagamento = new PagamentoFatura();
        pagamento.setFatura(fatura);
        pagamento.setContaId(conta.getId());
        pagamento.setValor(valorPagamento);
        pagamento.setDataPagamento(dataPagamento);
        pagamento.setObservacoes(dto != null ? dto.observacoes() : null);
        PagamentoFatura pagamentoSalvo = pagamentoFaturaRepository.save(pagamento);

        financeiroFaturamentoService.registrarLancamentoPagamentoFatura(
                pagamentoSalvo.getId(),
                conta,
                pagamentoSalvo.getValor(),
                pagamentoSalvo.getDataPagamento(),
                fatura.montarDescricaoPagamento(pagamentoSalvo.getValor()),
                pagamentoSalvo.getObservacoes()
        );

        if (fatura.getStatus() == StatusFatura.PAGA) {
            financeiroFaturamentoService.atualizarStatusLancamentosDaFatura(
                    fatura.getId(), StatusLancamento.EFETIVADO, dataPagamento);
        }

        return faturaMapper.toResponseDTO(faturaRepository.saveAndFlush(fatura));
    }

    @Transactional(readOnly = true)
    public List<PagamentoFaturaResponseDTO> listarPagamentos(Long faturaId) {
        buscarEntidadePorId(faturaId);
        List<PagamentoFatura> pagamentos = pagamentoFaturaRepository
                .findAllByFaturaIdOrderByDataPagamentoDescIdDesc(faturaId);
        if (pagamentos.isEmpty()) {
            return List.of();
        }

        Set<Long> contaIds = pagamentos.stream()
                .map(PagamentoFatura::getContaId)
                .collect(Collectors.toSet());
        Map<Long, String> nomesPorConta = financeiroFaturamentoService.mapearNomesContas(contaIds);

        return pagamentos.stream()
                .map(p -> pagamentoFaturaMapper.toResponseDTO(p, nomesPorConta.get(p.getContaId())))
                .toList();
    }

    @Transactional
    public FaturaResponseDTO estornarPagamento(Long faturaId, Long pagamentoId) {
        Fatura fatura = faturaRepository.findByIdForUpdate(faturaId)
                .orElseThrow(() -> new EntityNotFoundException("Fatura não encontrada."));
        PagamentoFatura pagamento = pagamentoFaturaRepository.findByIdAndFaturaIdForUpdate(pagamentoId, faturaId)
                .orElseThrow(() -> new EntityNotFoundException("Registro de pagamento não encontrado para esta fatura."));

        boolean estavaPaga = fatura.getStatus() == StatusFatura.PAGA;

        financeiroFaturamentoService.creditarContaPorEstornoPagamento(pagamento.getContaId(), pagamento.getValor());
        fatura.estornarPagamento(pagamento.getValor());

        if (estavaPaga && fatura.getStatus() != StatusFatura.PAGA) {
            financeiroFaturamentoService.atualizarStatusLancamentosDaFatura(
                    fatura.getId(), StatusLancamento.PENDENTE, null);
        }

        financeiroFaturamentoService.removerLancamentoPagamentoFatura(pagamento.getId());
        pagamentoFaturaRepository.delete(pagamento);
        return faturaMapper.toResponseDTO(faturaRepository.saveAndFlush(fatura));
    }

    private YearMonth avancarAtePrimeiraCompetenciaAberta(CartaoCredito cartao, YearMonth competenciaInicial) {
        YearMonth competencia = competenciaInicial;
        while (true) {
            String mesAnoTeste = CartaoCredito.formatarMesAno(competencia);
            Optional<Fatura> faturaExistente = faturaRepository.findByCartaoIdAndMesAno(cartao.getId(), mesAnoTeste);
            if (faturaExistente.isPresent() && !faturaExistente.get().isAberta()) {
                competencia = competencia.plusMonths(1);
            } else {
                return competencia;
            }
        }
    }

    private Fatura obterOuCriarProximaFaturaAbertaAPartirDe(CartaoCredito cartao, YearMonth competenciaInicial) {
        YearMonth competenciaAlvo = competenciaInicial;
        while (true) {
            String mesAnoAlvo = CartaoCredito.formatarMesAno(competenciaAlvo);
            Optional<Fatura> faturaAlvoOpt = faturaRepository.findByCartaoIdAndMesAno(cartao.getId(), mesAnoAlvo);
            if (faturaAlvoOpt.isPresent()) {
                Fatura faturaAlvo = faturaAlvoOpt.get();
                if (!faturaAlvo.isAberta()) {
                    competenciaAlvo = competenciaAlvo.plusMonths(1);
                    continue;
                }
                return faturaAlvo;
            }
            return criarNovaFatura(cartao, competenciaAlvo, mesAnoAlvo);
        }
    }

    private Fatura criarNovaFatura(CartaoCredito cartao, YearMonth competencia, String mesAno) {
        Fatura novaFatura = new Fatura();
        novaFatura.setCartao(cartao);
        novaFatura.setMesAno(mesAno);
        novaFatura.setValorTotal(BigDecimal.ZERO);
        novaFatura.setValorPago(BigDecimal.ZERO);
        novaFatura.setStatus(StatusFatura.ABERTA);
        novaFatura.setDataFechamento(cartao.calcularDataFechamento(competencia));
        novaFatura.setDataVencimento(cartao.calcularDataVencimento(competencia));
        return faturaRepository.save(novaFatura);
    }

    private BigDecimal validarENormalizarValorPagamento(BigDecimal valor) {
        if (valor == null || valor.compareTo(BigDecimal.ZERO) <= 0) {
            throw new RegraNegocioException("O valor do pagamento deve ser maior que zero.");
        }
        int casasDecimais = Math.max(valor.scale(), 0);
        int digitosInteiros = valor.precision() - valor.scale();
        if (casasDecimais > 2 || digitosInteiros > 17) {
            throw new RegraNegocioException(
                    "O valor do pagamento deve ter no máximo 17 dígitos inteiros e 2 casas decimais.");
        }
        return valor.setScale(2, RoundingMode.UNNECESSARY);
    }
}
