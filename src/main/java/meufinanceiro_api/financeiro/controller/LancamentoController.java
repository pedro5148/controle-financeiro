package meufinanceiro_api.financeiro.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import meufinanceiro_api.financeiro.dto.AtualizarValorLancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.EfetivacaoLancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoRequestDTO;
import meufinanceiro_api.financeiro.dto.LancamentoResponseDTO;
import meufinanceiro_api.financeiro.dto.LancamentoSugestaoDTO;
import meufinanceiro_api.financeiro.dto.LancamentoUpdateDTO;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaOperacaoResponseDTO;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecebimentoReceitaResponseDTO;
import meufinanceiro_api.financeiro.dto.ResumoMensalResponseDTO;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.service.LancamentoService;
import meufinanceiro_api.financeiro.service.RecebimentoReceitaService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@Tag(name = "Lançamentos", description = "Endpoints para gerenciamento de lançamentos financeiros (receitas, despesas e transferências)")
@RestController
@RequestMapping("/api/lancamentos")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class LancamentoController {

    private final LancamentoService lancamentoService;
    private final RecebimentoReceitaService recebimentoReceitaService;

    @Operation(summary = "Listar lançamentos", description = "Retorna uma página de lançamentos ordenada por data de lançamento decrescente, permitindo filtros combinados.")
    @GetMapping
    public ResponseEntity<Page<LancamentoResponseDTO>> listar(
            @RequestParam(required = false) String descricao,
            @RequestParam(required = false) TipoLancamento tipo,
            @RequestParam(required = false) StatusLancamento status,
            @RequestParam(required = false) Long contaId,
            @RequestParam(required = false) Long categoriaId,
            @RequestParam(required = false) Long subcategoriaId,
            @RequestParam(required = false) Long grupoParcelamentoId,
            @RequestParam(required = false) Long recorrenciaId,
            @RequestParam(required = false) Long cartaoCreditoId,
            @RequestParam(required = false) Long faturaId,
            @RequestParam(required = false) Integer mes,
            @RequestParam(required = false) Integer ano,
            @PageableDefault(sort = "dataLancamento", direction = Sort.Direction.DESC, size = 20) Pageable pageable) {

        return ResponseEntity.ok(lancamentoService.listar(
                descricao, tipo, status, contaId, categoriaId, subcategoriaId, grupoParcelamentoId, recorrenciaId, cartaoCreditoId, faturaId, mes, ano, pageable));
    }

    @Operation(summary = "Resumo mensal de pendências", description = "Retorna a quantidade e o valor total de despesas, receitas e transferências pendentes no mês informado. Cada fatura de cartão de crédito não paga (em aberto/fechada) com saldo restante no mês é contabilizada como 1 registro de despesa pendente com o valor do saldo restante da fatura.")
    @GetMapping("/resumo-mensal")
    public ResponseEntity<ResumoMensalResponseDTO> obterResumoMensal(
            @RequestParam(required = false) Integer mes,
            @RequestParam(required = false) Integer ano,
            @RequestParam(required = false) Long contaId) {
        return ResponseEntity.ok(lancamentoService.obterResumoMensal(mes, ano, contaId));
    }

    @Operation(summary = "Sugerir descrições de lançamentos (autocomplete)", description = "Retorna sugestões deduplicadas de descrições de lançamentos anteriores com base em busca parcial e similaridade de trigramas (pg_trgm), incluindo a categoria e subcategoria ativas mais recentes associadas a cada descrição.")
    @GetMapping("/sugestoes-descricao")
    public ResponseEntity<List<LancamentoSugestaoDTO>> sugerirDescricoes(
            @RequestParam String termo,
            @RequestParam(required = false) TipoLancamento tipo,
            @RequestParam(required = false, defaultValue = "10") int limite) {
        return ResponseEntity.ok(lancamentoService.sugerirDescricoes(termo, tipo, limite));
    }

    @Operation(summary = "Buscar lançamento por ID", description = "Retorna os detalhes de um lançamento específico informado pelo seu identificador único.")
    @GetMapping("/{id}")
    public ResponseEntity<LancamentoResponseDTO> buscarPorId(@PathVariable Long id) {
        return ResponseEntity.ok(lancamentoService.buscarPorId(id));
    }

    @Operation(summary = "Criar lançamento(s)", description = "Cadastra um lançamento avulso (NENHUMA), gera múltiplas parcelas (PARCELADO) ou cria uma regra de despesa fixa mensal com janela inicial de 12 meses (FIXO_MENSAL).")
    @PostMapping
    public ResponseEntity<List<LancamentoResponseDTO>> criar(@Valid @RequestBody LancamentoRequestDTO dto) {
        List<LancamentoResponseDTO> criados = lancamentoService.criarLancamentos(dto);
        return ResponseEntity.status(HttpStatus.CREATED).body(criados);
    }

    @Operation(summary = "Atualizar lançamento", description = "Atualiza um lançamento existente, realizando o estorno financeiro automático do estado anterior e aplicando o novo impacto no saldo. Também permite converter uma despesa comum avulsa para despesa no cartão de crédito, estornando a conta bancária se efetivada e vinculando à fatura aberta correspondente. Se atualizarPendentesDoGrupo=true em um lançamento parcelado, propaga descrição, valor, categoria, subcategoria, observações e conta para as demais parcelas pendentes do mesmo grupo.")
    @PutMapping("/{id}")
    public ResponseEntity<LancamentoResponseDTO> atualizar(
            @PathVariable Long id,
            @RequestParam(required = false, defaultValue = "false") boolean atualizarPendentesDoGrupo,
            @Valid @RequestBody LancamentoUpdateDTO dto) {
        return ResponseEntity.ok(lancamentoService.atualizar(id, dto, atualizarPendentesDoGrupo));
    }

    @Operation(summary = "Atualizar valor do lançamento", description = "Atualiza exclusivamente o valor final de um lançamento existente, preservando os demais campos, recalculando o impacto financeiro na mesma transação e sem propagar a alteração para outras parcelas do grupo.")
    @PatchMapping("/{id}/valor")
    public ResponseEntity<LancamentoResponseDTO> atualizarValor(
            @PathVariable Long id,
            @Valid @RequestBody AtualizarValorLancamentoRequestDTO dto) {
        return ResponseEntity.ok(lancamentoService.atualizarValor(id, dto));
    }

    @Operation(summary = "Efetivar lançamento (baixa rápida)", description = "Altera rapidamente o status de um lançamento normal PENDENTE para EFETIVADO, aplicando imediatamente o crédito/débito no saldo da conta bancária. Permite opcionalmente informar a data de efetivação e atualizar o valor ou a(s) conta(s) no momento da baixa.")
    @PatchMapping("/{id}/efetivar")
    public ResponseEntity<LancamentoResponseDTO> efetivar(
            @PathVariable Long id,
            @RequestParam(required = false) LocalDate dataEfetivacao,
            @Valid @RequestBody(required = false) EfetivacaoLancamentoRequestDTO dto) {
        return ResponseEntity.ok(lancamentoService.efetivar(id, dataEfetivacao, dto));
    }

    @Operation(summary = "Reabrir lançamento para pendente (estornar baixa)", description = "Reverte o status de um lançamento normal EFETIVADO para PENDENTE, estornando automaticamente o valor no saldo da conta bancária.")
    @PatchMapping("/{id}/pendente")
    public ResponseEntity<LancamentoResponseDTO> marcarComoPendente(@PathVariable Long id) {
        return ResponseEntity.ok(lancamentoService.marcarComoPendente(id));
    }

    @Operation(summary = "Registrar recebimento parcial, quitação ou recebimento com excedente autorizado de receita", description = "Registra um recebimento para um lançamento do tipo RECEITA, creditando somente o valor recebido na conta de destino, preservando o valor total previsto (ou aumentando-o automaticamente pelo excedente quando ajustarValorPrevisto=true) e efetivando a receita automaticamente quando o saldo restante chegar a zero.")
    @PostMapping("/{id}/recebimentos")
    public ResponseEntity<RecebimentoReceitaOperacaoResponseDTO> registrarRecebimento(
            @PathVariable Long id,
            @Valid @RequestBody RecebimentoReceitaRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(recebimentoReceitaService.registrarRecebimento(id, dto));
    }

    @Operation(summary = "Listar histórico de recebimentos da receita", description = "Retorna todos os recebimentos registrados para um lançamento do tipo RECEITA, ordenados por data de recebimento decrescente.")
    @GetMapping("/{id}/recebimentos")
    public ResponseEntity<List<RecebimentoReceitaResponseDTO>> listarRecebimentos(@PathVariable Long id) {
        return ResponseEntity.ok(recebimentoReceitaService.listarRecebimentos(id));
    }

    @Operation(summary = "Estornar recebimento da receita", description = "Estorna um recebimento específico de uma receita, debitando o valor na conta de destino original e retornando a receita para PENDENTE caso estivesse efetivada.")
    @DeleteMapping("/{id}/recebimentos/{recebimentoId}")
    public ResponseEntity<LancamentoResponseDTO> estornarRecebimento(
            @PathVariable Long id,
            @PathVariable Long recebimentoId) {
        return ResponseEntity.ok(recebimentoReceitaService.estornarRecebimento(id, recebimentoId));
    }

    @Operation(summary = "Excluir lançamento", description = "Remove fisicamente o lançamento e reverte seu impacto financeiro no saldo da conta caso estivesse efetivado. Se excluirPendentesDoGrupo=true em um lançamento parcelado, exclui também todas as demais parcelas pendentes do mesmo grupo. Se excluirProximos=true, exclui a parcela selecionada e as posteriores do mesmo grupo pela numeração das parcelas, preservando as anteriores. A operação é atômica e respeita as restrições das faturas. Os dois parâmetros não podem ser usados juntos.")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(
            @PathVariable Long id,
            @RequestParam(required = false, defaultValue = "false") boolean excluirPendentesDoGrupo,
            @RequestParam(required = false, defaultValue = "false") boolean excluirProximos) {
        lancamentoService.excluir(id, excluirPendentesDoGrupo, excluirProximos);
    }
}
