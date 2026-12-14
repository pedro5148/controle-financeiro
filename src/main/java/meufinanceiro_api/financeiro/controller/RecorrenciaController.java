package meufinanceiro_api.financeiro.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import meufinanceiro_api.financeiro.dto.EncerrarRecorrenciaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaResponseDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaUpdateDTO;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.service.RecorrenciaService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Recorrências", description = "Endpoints para gerenciamento de regras de despesas e receitas fixas mensais")
@RestController
@RequestMapping("/api/recorrencias")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class RecorrenciaController {

    private final RecorrenciaService recorrenciaService;

    @Operation(summary = "Listar recorrências", description = "Lista as regras de lançamentos fixos mensais (despesas e receitas), permitindo filtrar opcionalmente por situação ativa/inativa e por tipo.")
    @GetMapping
    public ResponseEntity<List<RecorrenciaResponseDTO>> listar(
            @RequestParam(required = false) Boolean ativo,
            @RequestParam(required = false) TipoLancamento tipo) {
        return ResponseEntity.ok(recorrenciaService.listar(ativo, tipo));
    }

    @Operation(summary = "Consultar recorrência por ID", description = "Retorna os detalhes completos e a situação de uma regra de lançamento fixo mensal para exibição e preenchimento de formulário.")
    @GetMapping("/{id}")
    public ResponseEntity<RecorrenciaResponseDTO> buscarPorId(@PathVariable Long id) {
        return ResponseEntity.ok(recorrenciaService.buscarPorId(id));
    }

    @Operation(summary = "Cadastrar recorrência fixa mensal", description = "Cria uma regra persistida de despesa ou receita fixa mensal e gera automaticamente os lançamentos da janela inicial de 12 meses em uma única transação.")
    @PostMapping
    public ResponseEntity<RecorrenciaResponseDTO> criar(
            @Valid @RequestBody RecorrenciaRequestDTO dto) {
        RecorrenciaResponseDTO criada = recorrenciaService.criar(dto);
        return ResponseEntity.status(HttpStatus.CREATED).body(criada);
    }

    @Operation(summary = "Editar recorrência a partir de uma competência", description = "Atualiza a regra de recorrência para futuras gerações e propaga as alterações para os lançamentos PENDENTES sem recebimentos registrados a partir da competência informada, preservando ocorrências efetivadas ou parcialmente recebidas.")
    @PutMapping("/{id}")
    public ResponseEntity<RecorrenciaResponseDTO> atualizarAPartirDeCompetencia(
            @PathVariable Long id,
            @Valid @RequestBody RecorrenciaUpdateDTO dto) {
        return ResponseEntity.ok(recorrenciaService.atualizarAPartirDeCompetencia(id, dto));
    }

    @Operation(summary = "Encerrar recorrência a partir de uma competência", description = "Define a competência de encerramento da regra para interromper novas gerações e opcionalmente cancela os lançamentos futuros PENDENTES sem recebimentos registrados a partir da competência informada, preservando ocorrências efetivadas ou parcialmente recebidas.")
    @PatchMapping("/{id}/encerrar")
    public ResponseEntity<RecorrenciaResponseDTO> encerrar(
            @PathVariable Long id,
            @Valid @RequestBody EncerrarRecorrenciaRequestDTO dto) {
        return ResponseEntity.ok(recorrenciaService.encerrar(id, dto));
    }
}
