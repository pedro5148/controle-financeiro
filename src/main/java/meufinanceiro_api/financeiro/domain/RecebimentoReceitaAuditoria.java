package meufinanceiro_api.financeiro.domain;

import jakarta.persistence.*;
import lombok.*;
import meufinanceiro_api.financeiro.enums.TipoEventoAuditoriaRecebimento;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "recebimentos_receitas_auditoria",
        indexes = {
                @Index(name = "idx_recebimentos_auditoria_lancamento_id", columnList = "lancamento_id")
        }
)
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor
public class RecebimentoReceitaAuditoria {

    @EqualsAndHashCode.Include
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "lancamento_id", nullable = false)
    private Long lancamentoId;

    @Column(name = "recebimento_id")
    private Long recebimentoId;

    @Column(name = "conta_id", nullable = false)
    private Long contaId;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_evento", nullable = false, length = 40)
    private TipoEventoAuditoriaRecebimento tipoEvento;

    @Column(name = "valor_recebimento", nullable = false, precision = 19, scale = 2)
    private BigDecimal valorRecebimento;

    @Column(name = "valor_previsto_anterior", nullable = false, precision = 19, scale = 2)
    private BigDecimal valorPrevistoAnterior;

    @Column(name = "valor_previsto_posterior", nullable = false, precision = 19, scale = 2)
    private BigDecimal valorPrevistoPosterior;

    @Column(name = "valor_excedente", nullable = false, precision = 19, scale = 2)
    private BigDecimal valorExcedente;

    @Column(name = "data_recebimento", nullable = false)
    private LocalDate dataRecebimento;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private LocalDateTime criadoEm;

    @PrePersist
    protected void onCreate() {
        if (this.criadoEm == null) {
            this.criadoEm = LocalDateTime.now();
        }
    }
}
