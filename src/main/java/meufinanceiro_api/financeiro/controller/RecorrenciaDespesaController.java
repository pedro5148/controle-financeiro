package meufinanceiro_api.financeiro.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import meufinanceiro_api.financeiro.dto.EncerrarRecorrenciaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaRequestDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaResponseDTO;
import meufinanceiro_api.financeiro.dto.RecorrenciaDespesaUpdateDTO;
import meufinanceiro_api.financeiro.service.RecorrenciaDespesaService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Recorrências de Despesas", description = "Endpoints para gerenciamento de regras de despesas fixas mensais")
@RestController
@RequestMapping("/api/recorrencias")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class RecorrenciaDespesaController {

    private final RecorrenciaDespesaService recorrenciaDespesaService;

    @Operation(summary = "Listar recorrências de despesas", description = "Lista as regras de despesas fixas mensais, permitindo filtrar opcionalmente por situação ativa/inativa.")
    @GetMapping
    public ResponseEntity<List<RecorrenciaDespesaResponseDTO>> listar(
            @RequestParam(required = false) Boolean ativo) {
        return ResponseEntity.ok(recorrenciaDespesaService.listar(ativo));
    }

    @Operation(summary = "Consultar recorrência por ID", description = "Retorna os detalhes completos e a situação de uma regra de despesa fixa mensal para exibição e preenchimento de formulário.")
    @GetMapping("/{id}")
    public ResponseEntity<RecorrenciaDespesaResponseDTO> buscarPorId(@PathVariable Long id) {
        return ResponseEntity.ok(recorrenciaDespesaService.buscarPorId(id));
    }

    @Operation(summary = "Cadastrar despesa fixa mensal", description = "Cria uma regra persistida de despesa fixa mensal e gera automaticamente os lançamentos da janela inicial de 12 meses em uma única transação.")
    @PostMapping
    public ResponseEntity<RecorrenciaDespesaResponseDTO> criar(
            @Valid @RequestBody RecorrenciaDespesaRequestDTO dto) {
        RecorrenciaDespesaResponseDTO criada = recorrenciaDespesaService.criar(dto);
        return ResponseEntity.status(HttpStatus.CREATED).body(criada);
    }

    @Operation(summary = "Editar recorrência a partir de uma competência", description = "Atualiza a regra de recorrência para futuras gerações e propaga as alterações para os lançamentos PENDENTES a partir da competência informada, preservando ocorrências já efetivadas.")
    @PutMapping("/{id}")
    public ResponseEntity<RecorrenciaDespesaResponseDTO> atualizarAPartirDeCompetencia(
            @PathVariable Long id,
            @Valid @RequestBody RecorrenciaDespesaUpdateDTO dto) {
        return ResponseEntity.ok(recorrenciaDespesaService.atualizarAPartirDeCompetencia(id, dto));
    }

    @Operation(summary = "Encerrar recorrência a partir de uma competência", description = "Inativa a regra de recorrência para interromper novas gerações e opcionalmente cancela os lançamentos futuros PENDENTES a partir da competência informada, preservando o histórico efetivado.")
    @PatchMapping("/{id}/encerrar")
    public ResponseEntity<RecorrenciaDespesaResponseDTO> encerrar(
            @PathVariable Long id,
            @Valid @RequestBody EncerrarRecorrenciaRequestDTO dto) {
        return ResponseEntity.ok(recorrenciaDespesaService.encerrar(id, dto));
    }
}
