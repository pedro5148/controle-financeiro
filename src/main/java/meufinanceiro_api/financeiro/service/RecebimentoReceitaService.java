package meufinanceiro_api.financeiro.service;

import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import meufinanceiro_api.financeiro.domain.Conta;
import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.domain.RecebimentoReceita;
import meufinanceiro_api.financeiro.domain.RecebimentoReceitaAuditoria;
import meufinanceiro_api.financeiro.dto.LancamentoResponseDTO;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaOperacaoResponseDTO;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaResponseDTO;
import meufinanceiro_api.financeiro.enums.TipoEventoAuditoriaRecebimento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;
import meufinanceiro_api.financeiro.mapper.LancamentoMapper;
import meufinanceiro_api.financeiro.mapper.RecebimentoReceitaMapper;
import meufinanceiro_api.financeiro.repository.ContaRepository;
import meufinanceiro_api.financeiro.repository.LancamentoRepository;
import meufinanceiro_api.financeiro.repository.RecebimentoReceitaAuditoriaRepository;
import meufinanceiro_api.financeiro.repository.RecebimentoReceitaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class RecebimentoReceitaService {

    private final LancamentoRepository lancamentoRepository;
    private final ContaRepository contaRepository;
    private final RecebimentoReceitaRepository recebimentoReceitaRepository;
    private final RecebimentoReceitaAuditoriaRepository recebimentoReceitaAuditoriaRepository;
    private final RecebimentoReceitaMapper recebimentoReceitaMapper;
    private final LancamentoMapper lancamentoMapper;

    @Transactional
    public RecebimentoReceitaOperacaoResponseDTO registrarRecebimento(Long lancamentoId, RecebimentoReceitaRequestDTO dto) {
        if (dto == null) {
            throw new RegraNegocioException("Os dados do recebimento são obrigatórios.");
        }
        if (dto.valor() == null || dto.valor().compareTo(BigDecimal.ZERO) <= 0) {
            throw new RegraNegocioException("O valor do recebimento deve ser maior que zero.");
        }
        BigDecimal valorSemZeros = dto.valor().stripTrailingZeros();
        if (valorSemZeros.scale() > 2) {
            throw new RegraNegocioException("O valor do recebimento deve ter no máximo 2 casas decimais.");
        }
        BigDecimal valorRecebido = valorSemZeros.setScale(2, RoundingMode.UNNECESSARY);
        if (valorRecebido.compareTo(LancamentoAjusteCalculator.LIMITE_MAXIMO_VALOR) > 0) {
            throw new RegraNegocioException("O valor do recebimento não pode ultrapassar R$ 999.999.999.999,99.");
        }
        if (dto.contaId() == null) {
            throw new RegraNegocioException("A conta de destino é obrigatória.");
        }
        if (dto.dataRecebimento() == null) {
            throw new RegraNegocioException("A data do recebimento é obrigatória.");
        }

        // Lock pessimista no lançamento primeiro para serializar recebimentos simultâneos da mesma receita
        Lancamento lancamento = lancamentoRepository.findByIdForUpdate(lancamentoId)
                .orElseThrow(() -> new EntityNotFoundException("Lançamento não encontrado."));

        if (lancamento.getTipo() != TipoLancamento.RECEITA) {
            throw new RegraNegocioException("Recebimentos parciais são permitidos apenas para lançamentos do tipo RECEITA.");
        }

        // Lock pessimista na conta de destino (ordem consistente: Lancamento -> Conta)
        Conta conta = contaRepository.findByIdForUpdate(dto.contaId())
                .orElseThrow(() -> new EntityNotFoundException("Conta de destino não encontrada."));

        if (!conta.isAtivo()) {
            throw new RegraNegocioException("Não é possível registrar o recebimento em uma conta inativa.");
        }

        LocalDate dataRecebimento = dto.dataRecebimento();
        boolean ajustarValorPrevisto = Boolean.TRUE.equals(dto.ajustarValorPrevisto());

        BigDecimal valorPrevistoAnterior = lancamento.getValor();
        BigDecimal valorExcedente = lancamento.registrarRecebimento(valorRecebido, dataRecebimento, ajustarValorPrevisto);
        BigDecimal valorPrevistoPosterior = lancamento.getValor();

        conta.creditar(valorRecebido);

        RecebimentoReceita recebimento = new RecebimentoReceita();
        recebimento.setLancamento(lancamento);
        recebimento.setConta(conta);
        recebimento.setValor(valorRecebido);
        recebimento.setDataRecebimento(dataRecebimento);
        recebimento.setObservacoes(dto.observacoes() != null && !dto.observacoes().isBlank()
                ? dto.observacoes().trim()
                : null);
        recebimento.setValorPrevistoAnterior(valorPrevistoAnterior);
        recebimento.setValorPrevistoPosterior(valorPrevistoPosterior);
        recebimento.setValorExcedente(valorExcedente);

        RecebimentoReceita recebimentoSalvo = recebimentoReceitaRepository.save(recebimento);
        if (valorExcedente.compareTo(BigDecimal.ZERO) > 0) {
            registrarAuditoria(
                    lancamento.getId(),
                    recebimentoSalvo.getId(),
                    conta.getId(),
                    TipoEventoAuditoriaRecebimento.AJUSTE_EXCEDENTE,
                    valorRecebido,
                    valorPrevistoAnterior,
                    valorPrevistoPosterior,
                    valorExcedente,
                    dataRecebimento
            );
        }

        contaRepository.save(conta);
        Lancamento lancamentoSalvo = lancamentoRepository.saveAndFlush(lancamento);

        RecebimentoReceitaResponseDTO recebimentoDTO = recebimentoReceitaMapper.toResponseDTO(recebimentoSalvo);

        return new RecebimentoReceitaOperacaoResponseDTO(
                recebimentoDTO,
                lancamentoSalvo.getId(),
                valorPrevistoAnterior,
                lancamentoSalvo.getValor(),
                valorExcedente,
                lancamentoSalvo.getValorRecebidoSeguro(),
                lancamentoSalvo.getSaldoRestante(),
                lancamentoSalvo.getStatus(),
                lancamentoSalvo.getDataEfetivacao()
        );
    }

    @Transactional(readOnly = true)
    public List<RecebimentoReceitaResponseDTO> listarRecebimentos(Long lancamentoId) {
        Lancamento lancamento = lancamentoRepository.findById(lancamentoId)
                .orElseThrow(() -> new EntityNotFoundException("Lançamento não encontrado."));

        if (lancamento.getTipo() != TipoLancamento.RECEITA) {
            throw new RegraNegocioException("A consulta de recebimentos parciais é permitida apenas para lançamentos do tipo RECEITA.");
        }

        return recebimentoReceitaRepository.findAllByLancamentoIdOrderByDataRecebimentoDescIdDesc(lancamentoId)
                .stream()
                .map(recebimentoReceitaMapper::toResponseDTO)
                .toList();
    }

    @Transactional
    public LancamentoResponseDTO estornarRecebimento(Long lancamentoId, Long recebimentoId) {
        // Lock pessimista na mesma ordem (Lancamento -> Conta) para evitar deadlocks e duplicidade de estorno
        Lancamento lancamento = lancamentoRepository.findByIdForUpdate(lancamentoId)
                .orElseThrow(() -> new EntityNotFoundException("Lançamento não encontrado."));

        if (lancamento.getTipo() != TipoLancamento.RECEITA) {
            throw new RegraNegocioException("Estorno de recebimento é permitido apenas para lançamentos do tipo RECEITA.");
        }

        RecebimentoReceita recebimento = recebimentoReceitaRepository.findByIdAndLancamentoId(recebimentoId, lancamentoId)
                .orElseThrow(() -> new EntityNotFoundException("Registro de recebimento não encontrado para esta receita."));

        Conta conta = contaRepository.findByIdForUpdate(recebimento.getConta().getId())
                .orElseThrow(() -> new EntityNotFoundException("Conta vinculada ao recebimento não encontrada."));

        BigDecimal valorPrevistoAnterior = lancamento.getValor();
        BigDecimal valorExcedente = recebimento.getValorExcedenteSeguro();

        conta.debitar(recebimento.getValor());
        lancamento.estornarRecebimento(recebimento.getValor(), valorExcedente);
        BigDecimal valorPrevistoPosterior = lancamento.getValor();

        if (valorExcedente.compareTo(BigDecimal.ZERO) > 0) {
            registrarAuditoria(
                    lancamento.getId(),
                    recebimento.getId(),
                    conta.getId(),
                    TipoEventoAuditoriaRecebimento.ESTORNO_AJUSTE_EXCEDENTE,
                    recebimento.getValor(),
                    valorPrevistoAnterior,
                    valorPrevistoPosterior,
                    valorExcedente,
                    recebimento.getDataRecebimento()
            );
        }

        recebimentoReceitaRepository.delete(recebimento);
        contaRepository.save(conta);
        Lancamento lancamentoSalvo = lancamentoRepository.saveAndFlush(lancamento);

        return lancamentoMapper.toResponseDTO(lancamentoSalvo);
    }

    private void registrarAuditoria(
            Long lancamentoId,
            Long recebimentoId,
            Long contaId,
            TipoEventoAuditoriaRecebimento tipoEvento,
            BigDecimal valorRecebimento,
            BigDecimal valorPrevistoAnterior,
            BigDecimal valorPrevistoPosterior,
            BigDecimal valorExcedente,
            LocalDate dataRecebimento) {
        RecebimentoReceitaAuditoria auditoria = new RecebimentoReceitaAuditoria();
        auditoria.setLancamentoId(lancamentoId);
        auditoria.setRecebimentoId(recebimentoId);
        auditoria.setContaId(contaId);
        auditoria.setTipoEvento(tipoEvento);
        auditoria.setValorRecebimento(valorRecebimento);
        auditoria.setValorPrevistoAnterior(valorPrevistoAnterior);
        auditoria.setValorPrevistoPosterior(valorPrevistoPosterior);
        auditoria.setValorExcedente(valorExcedente);
        auditoria.setDataRecebimento(dataRecebimento);
        recebimentoReceitaAuditoriaRepository.save(auditoria);
    }
}
