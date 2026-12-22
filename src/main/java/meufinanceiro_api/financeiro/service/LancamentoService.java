package meufinanceiro_api.financeiro.service;

import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import meufinanceiro_api.faturamento.domain.CartaoCredito;
import meufinanceiro_api.faturamento.repository.FaturaRepository;
import meufinanceiro_api.faturamento.service.FaturamentoConsultaService;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.dto.AtualizarValorLancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.CategoriaResponseDTO;
import meufinanceiro_api.financeiro.dto.EfetivacaoLancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoResponseDTO;
import meufinanceiro_api.financeiro.dto.LancamentoSugestaoDTO;
import meufinanceiro_api.financeiro.dto.LancamentoUpdateDTO;
import meufinanceiro_api.financeiro.dto.ResumoMensalResponseDTO;
import meufinanceiro_api.financeiro.dto.ResumoPendenteTipoDTO;
import meufinanceiro_api.financeiro.dto.SubcategoriaResponseDTO;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.enums.TipoRecorrencia;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.mapper.LancamentoMapper;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.LancamentoSpecification;
import meufinanceiro_api.financeiro.service.strategy.LancamentoStrategy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

@Service
@RequiredArgsConstructor
public class LancamentoService {

    private final LancamentoRepository lancamentoRepository;
    private final ContaRepository contaRepository;
    private final FaturamentoConsultaService faturamentoConsultaService;
    private final LancamentoMapper lancamentoMapper;
    private final List<LancamentoStrategy> lancamentoStrategies;

    @Transactional(readOnly = true)
    public ResumoMensalResponseDTO obterResumoMensal(Integer mes, Integer ano, Long contaId) {
        LocalDate hoje = LocalDate.now();
        int mesFiltro = (mes != null) ? mes : hoje.getMonthValue();
        int anoFiltro = (ano != null) ? ano : hoje.getYear();

        if (mesFiltro < 1 || mesFiltro > 12) {
            throw new RegraNegocioException("O mês informado deve estar entre 1 e 12.");
        }

        YearMonth competencia = YearMonth.of(anoFiltro, mesFiltro);
        LocalDate inicioMes = competencia.atDay(1);
        LocalDate fimMes = competencia.atEndOfMonth();

        List<LancamentoRepository.ResumoPendenteTipoProjection> resumosNormais =
                lancamentoRepository.resumirPendentesNormaisPorPeriodo(inicioMes, fimMes, contaId);

        long qtdDespesas = 0L;
        BigDecimal valorDespesas = BigDecimal.ZERO;

        long qtdReceitas = 0L;
        BigDecimal valorReceitas = BigDecimal.ZERO;

        long qtdTransferencias = 0L;
        BigDecimal valorTransferencias = BigDecimal.ZERO;

        for (LancamentoRepository.ResumoPendenteTipoProjection item : resumosNormais) {
            long qtd = item.getQuantidade() != null ? item.getQuantidade() : 0L;
            BigDecimal valor = item.getValorTotal() != null ? item.getValorTotal() : BigDecimal.ZERO;

            switch (item.getTipo()) {
                case DESPESA -> {
                    qtdDespesas += qtd;
                    valorDespesas = valorDespesas.add(valor);
                }
                case RECEITA -> {
                    qtdReceitas += qtd;
                    valorReceitas = valorReceitas.add(valor);
                }
                case TRANSFERENCIA -> {
                    qtdTransferencias += qtd;
                    valorTransferencias = valorTransferencias.add(valor);
                }
            }
        }

        String mesAnoFatura = CartaoCredito.formatarMesAno(competencia);
        FaturaRepository.ResumoFaturaPendenteProjection resumoFaturas =
                faturamentoConsultaService.resumirFaturasPendentesPorMesAno(mesAnoFatura, contaId);

        if (resumoFaturas != null) {
            long qtdFaturas = resumoFaturas.getQuantidade() != null ? resumoFaturas.getQuantidade() : 0L;
            BigDecimal valorFaturas = resumoFaturas.getValorTotal() != null ? resumoFaturas.getValorTotal() : BigDecimal.ZERO;
            qtdDespesas += qtdFaturas;
            valorDespesas = valorDespesas.add(valorFaturas);
        }

        return new ResumoMensalResponseDTO(
                mesFiltro,
                anoFiltro,
                new ResumoPendenteTipoDTO(qtdDespesas, valorDespesas),
                new ResumoPendenteTipoDTO(qtdReceitas, valorReceitas),
                new ResumoPendenteTipoDTO(qtdTransferencias, valorTransferencias)
        );
    }

    @Transactional(readOnly = true)
    public Page<LancamentoResponseDTO> listar(
            String descricao,
            TipoLancamento tipo,
            StatusLancamento status,
            Long contaId,
            Long categoriaId,
            Long subcategoriaId,
            Long grupoParcelamentoId,
            Long recorrenciaId,
            Long cartaoCreditoId,
            Long faturaId,
            Integer mes,
            Integer ano,
            Pageable pageable) {
        Specification<Lancamento> spec = LancamentoSpecification
                .filtroAvancado(descricao, tipo, status, contaId, categoriaId, subcategoriaId, grupoParcelamentoId, recorrenciaId, cartaoCreditoId, faturaId, mes, ano);
        Page<Lancamento> paginasEntidade = lancamentoRepository.findAll(spec, pageable);
        return paginasEntidade.map(lancamentoMapper::toResponseDTO);
    }

    @Transactional(readOnly = true)
    public List<LancamentoSugestaoDTO> sugerirDescricoes(String termo, TipoLancamento tipo, int limite) {
        if (termo == null) {
            return List.of();
        }
        String termoLimpo = termo.trim().replaceAll("\\s+", " ");
        if (termoLimpo.length() < 3) {
            return List.of();
        }
        int limiteSeguro = Math.clamp(limite, 1, 20);
        String tipoStr = (tipo != null) ? tipo.name() : null;

        return lancamentoRepository.buscarSugestoesPorDescricao(termoLimpo, tipoStr, limiteSeguro)
                .stream()
                .map(p -> {
                    CategoriaResponseDTO cat = (p.getCategoriaId() != null && Boolean.TRUE.equals(p.getCategoriaAtivo()))
                            ? new CategoriaResponseDTO(
                                    p.getCategoriaId(),
                                    p.getCategoriaNome(),
                                    p.getCategoriaAtivo(),
                                    Boolean.TRUE.equals(p.getCategoriaIncluirNaProjecaoRenda()),
                                    null)
                            : null;
                    SubcategoriaResponseDTO sub = (cat != null && p.getSubcategoriaId() != null && Boolean.TRUE.equals(p.getSubcategoriaAtivo()))
                            ? new SubcategoriaResponseDTO(p.getSubcategoriaId(), p.getSubcategoriaNome(), p.getSubcategoriaAtivo())
                            : null;
                    return new LancamentoSugestaoDTO(p.getDescricao(), cat, sub);
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public LancamentoResponseDTO buscarPorId(Long id) {
        return lancamentoRepository.findById(id)
                .map(lancamentoMapper::toResponseDTO)
                .orElseThrow(() -> new EntityNotFoundException("Lançamento não encontrado."));
    }

    @Transactional
    public List<LancamentoResponseDTO> criarLancamentos(LancamentoRequestDTO dto) {
        LancamentoStrategy strategy = lancamentoStrategies.stream()
                .filter(s -> s.isApplicable(dto))
                .findFirst()
                .orElseThrow(() -> new RegraNegocioException("Estratégia não suportada para o lançamento solicitado."));
        return strategy.processar(dto);
    }

    @Transactional
    public LancamentoResponseDTO atualizar(Long id, LancamentoUpdateDTO dto, boolean atualizarPendentesDoGrupo) {
        Lancamento existente = lancamentoRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Lançamento não encontrado."));

        if (existente.getPagamentoFaturaId() != null) {
            throw new RegraNegocioException(
                    "Movimentações de pagamento de fatura não podem ser editadas diretamente. Caso necessário, estorne o pagamento nos detalhes da fatura.");
        }

        if (existente.possuiRecebimentosRegistrados() && dto.cartaoCreditoId() != null) {
            throw new RegraNegocioException(
                    "Não é possível converter para cartão de crédito uma receita que possui recebimentos registrados.");
        }

        LancamentoStrategy strategyOrigem = lancamentoStrategies.stream()
                .filter(s -> s.isApplicable(existente))
                .findFirst()
                .orElseThrow(() -> new RegraNegocioException("Estratégia não suportada para o lançamento original."));

        if (strategyOrigem.isApplicable(dto)) {
            return strategyOrigem.atualizar(existente, dto, atualizarPendentesDoGrupo);
        }

        LancamentoStrategy strategyDestino = lancamentoStrategies.stream()
                .filter(s -> s.isApplicable(dto))
                .findFirst()
                .orElseThrow(() -> new RegraNegocioException("Estratégia não suportada para a atualização solicitada."));

        if (strategyDestino.suportaConversaoDe(existente)) {
            return strategyDestino.converter(existente, dto, atualizarPendentesDoGrupo);
        }

        throw new RegraNegocioException(
                "Não é permitido converter um lançamento de cartão de crédito para conta bancária. Exclua o lançamento e crie um novo.");
    }

    @Transactional
    public LancamentoResponseDTO atualizarValor(Long id, AtualizarValorLancamentoRequestDTO dto) {
        if (dto == null || dto.valor() == null) {
            throw new RegraNegocioException("O valor é obrigatório.");
        }

        Lancamento existente = lancamentoRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Lançamento não encontrado."));

        if (existente.getPagamentoFaturaId() != null) {
            throw new RegraNegocioException(
                    "Movimentações de pagamento de fatura não podem ser editadas diretamente. Caso necessário, estorne o pagamento nos detalhes da fatura.");
        }

        LancamentoStrategy strategy = lancamentoStrategies.stream()
                .filter(s -> s.isApplicable(existente))
                .findFirst()
                .orElseThrow(() -> new RegraNegocioException("Estratégia não suportada para o lançamento original."));

        return strategy.atualizarValor(existente, dto.valor());
    }

    @Transactional
    public LancamentoResponseDTO efetivar(Long id, LocalDate dataEfetivacao) {
        return efetivar(id, dataEfetivacao, null);
    }

    @Transactional
    public LancamentoResponseDTO efetivar(Long id, LocalDate dataEfetivacao, EfetivacaoLancamentoRequestDTO dto) {
        Lancamento lancamento = lancamentoRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Lançamento não encontrado."));

        if (lancamento.getPagamentoFaturaId() != null) {
            throw new RegraNegocioException(
                    "Movimentações de pagamento de fatura já nascem efetivadas e são controladas pela fatura.");
        }

        if (lancamento.getCartaoCreditoId() != null) {
            throw new RegraNegocioException(
                    "Lançamentos no cartão de crédito só podem ser efetivados por meio do pagamento da fatura.");
        }

        if (lancamento.getStatus() == StatusLancamento.EFETIVADO) {
            throw new RegraNegocioException("Este lançamento já se encontra efetivado.");
        }

        if (lancamento.possuiRecebimentosRegistrados()) {
            throw new RegraNegocioException(
                    "Esta receita possui recebimentos parciais registrados. Utilize a operação de recebimento para quitar o saldo restante.");
        }

        if (dto != null) {
            if (dto.valor() != null) {
                LancamentoAjusteCalculator.aplicarAlteracaoValorNaEfetivacao(lancamento, dto.valor());
            }

            if (dto.contaId() != null) {
                Conta novaConta = contaRepository.findById(dto.contaId())
                        .orElseThrow(() -> new EntityNotFoundException("Conta não encontrada"));
                lancamento.setConta(novaConta);
            }

            if (dto.contaDestinoId() != null) {
                if (lancamento.getTipo() != TipoLancamento.TRANSFERENCIA) {
                    throw new RegraNegocioException("A conta de destino só deve ser informada em lançamentos do tipo TRANSFERENCIA.");
                }
                Conta novaContaDestino = contaRepository.findById(dto.contaDestinoId())
                        .orElseThrow(() -> new EntityNotFoundException("Conta de destino não encontrada"));
                lancamento.setContaDestino(novaContaDestino);
            }
        }

        if (lancamento.getConta() == null || !lancamento.getConta().isAtivo()) {
            throw new RegraNegocioException("Não é possível efetivar o lançamento em uma conta inativa ou inexistente.");
        }

        BigDecimal valor = lancamento.getValor();
        switch (lancamento.getTipo()) {
            case RECEITA -> lancamento.getConta().creditar(valor);
            case DESPESA -> lancamento.getConta().debitar(valor);
            case TRANSFERENCIA -> {
                if (lancamento.getContaDestino() == null || !lancamento.getContaDestino().isAtivo()) {
                    throw new RegraNegocioException("Não é possível efetivar a transferência para uma conta de destino inativa ou inexistente.");
                }
                if (lancamento.getConta().getId() != null
                        && lancamento.getConta().getId().equals(lancamento.getContaDestino().getId())) {
                    throw new RegraNegocioException("A conta de destino deve ser diferente da conta de origem.");
                }
                lancamento.getConta().debitar(valor);
                lancamento.getContaDestino().creditar(valor);
            }
        }

        LocalDate dataEfetivacaoFinal = (dto != null && dto.dataEfetivacao() != null)
                ? dto.dataEfetivacao()
                : (dataEfetivacao != null ? dataEfetivacao : LocalDate.now());

        lancamento.setStatus(StatusLancamento.EFETIVADO);
        lancamento.setDataEfetivacao(dataEfetivacaoFinal);

        Lancamento salvo = lancamentoRepository.saveAndFlush(lancamento);
        return lancamentoMapper.toResponseDTO(salvo);
    }

    @Transactional
    public LancamentoResponseDTO marcarComoPendente(Long id) {
        Lancamento lancamento = lancamentoRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Lançamento não encontrado."));

        if (lancamento.getPagamentoFaturaId() != null) {
            throw new RegraNegocioException(
                    "Movimentações de pagamento de fatura não podem ser alteradas para pendente. Para desfazer, estorne o pagamento nos detalhes da fatura.");
        }

        if (lancamento.getCartaoCreditoId() != null) {
            throw new RegraNegocioException(
                    "O status de lançamentos no cartão de crédito é controlado pelo pagamento da fatura.");
        }

        if (lancamento.getStatus() == StatusLancamento.PENDENTE) {
            throw new RegraNegocioException("Este lançamento já se encontra pendente.");
        }

        if (lancamento.possuiRecebimentosRegistrados()) {
            throw new RegraNegocioException(
                    "Esta receita possui recebimentos registrados. Para reabri-la ou desfazer valores, estorne os recebimentos individuais.");
        }

        BigDecimal valor = lancamento.getValor();
        switch (lancamento.getTipo()) {
            case DESPESA -> lancamento.getConta().creditar(valor);
            case RECEITA -> lancamento.getConta().debitar(valor);
            case TRANSFERENCIA -> {
                lancamento.getConta().creditar(valor);
                if (lancamento.getContaDestino() != null) {
                    lancamento.getContaDestino().debitar(valor);
                }
            }
        }

        lancamento.setStatus(StatusLancamento.PENDENTE);
        lancamento.setDataEfetivacao(null);

        Lancamento salvo = lancamentoRepository.saveAndFlush(lancamento);
        return lancamentoMapper.toResponseDTO(salvo);
    }

    @Transactional
    public void excluir(Long id, boolean excluirPendentesDoGrupo, boolean excluirProximos) {
        if (excluirPendentesDoGrupo && excluirProximos) {
            throw new RegraNegocioException("Informe apenas um alcance de exclusão.");
        }
        if (!excluirProximos) {
            excluir(id, excluirPendentesDoGrupo);
            return;
        }
        Lancamento selecionado = lancamentoRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Lançamento não encontrado para exclusão."));
        if (selecionado.getPagamentoFaturaId() != null) {
            throw new RegraNegocioException(
                    "Movimentações de pagamento de fatura não podem ser excluídas diretamente. Para desfazer, estorne o pagamento nos detalhes da fatura.");
        }
        if (selecionado.getGrupoParcelamentoId() == null || selecionado.getParcelaAtual() == null) {
            throw new RegraNegocioException("A exclusão dos próximos lançamentos exige uma parcela de um parcelamento.");
        }

        LancamentoStrategy strategy = lancamentoStrategies.stream()
                .filter(s -> s.isApplicable(selecionado))
                .findFirst()
                .orElseThrow(() -> new RegraNegocioException("Estratégia não suportada para exclusão."));

        List<Lancamento> parcelas = lancamentoRepository
                .findByGrupoParcelamentoIdAndParcelaAtualGreaterThanEqualOrderByParcelaAtualAsc(
                        selecionado.getGrupoParcelamentoId(), selecionado.getParcelaAtual());
        // A mesma transação estorna cada parcela e desfaz tudo se alguma exclusão falhar.
        for (Lancamento parcela : parcelas) {
            strategy.excluir(parcela, false);
        }
    }

    @Transactional
    public void excluir(Long id, boolean excluirPendentesDoGrupo) {
        Lancamento existente = lancamentoRepository.findById(id)
                .orElseGet(() -> {
                    if (excluirPendentesDoGrupo) {
                        return lancamentoRepository.findFirstByGrupoParcelamentoIdAndStatus(id, StatusLancamento.PENDENTE)
                                .orElseThrow(() -> new EntityNotFoundException("Lançamento ou grupo de parcelas pendentes não encontrado para exclusão."));
                    }
                    throw new EntityNotFoundException("Lançamento não encontrado para exclusão.");
                });

        if (existente.getPagamentoFaturaId() != null) {
            throw new RegraNegocioException(
                    "Movimentações de pagamento de fatura não podem ser excluídas diretamente. Para desfazer, estorne o pagamento nos detalhes da fatura.");
        }

        if (excluirPendentesDoGrupo && existente.getTipoRecorrencia() == TipoRecorrencia.FIXO_MENSAL) {
            throw new RegraNegocioException(
                    "Para cancelar ocorrências futuras de um lançamento fixo mensal, utilize o endpoint de encerramento da recorrência.");
        }

        LancamentoStrategy strategy = lancamentoStrategies.stream()
                .filter(s -> s.isApplicable(existente))
                .findFirst()
                .orElseThrow(() -> new RegraNegocioException("Estratégia não suportada para exclusão."));

        strategy.excluir(existente, excluirPendentesDoGrupo);
    }
}
