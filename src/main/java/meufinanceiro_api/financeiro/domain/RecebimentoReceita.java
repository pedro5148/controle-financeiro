package meufinanceiro_api.financeiro.domain;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(
        name = "recebimentos_receitas",
        indexes = {
                @Index(name = "idx_recebimentos_receitas_lancamento_id", columnList = "lancamento_id"),
                @Index(name = "idx_recebimentos_receitas_conta_data", columnList = "conta_id, data_recebimento")
        }
)
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor
public class RecebimentoReceita {

    @EqualsAndHashCode.Include
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "lancamento_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_recebimentos_receitas_lancamento_id")
    )
    private Lancamento lancamento;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "conta_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_recebimentos_receitas_conta_id")
    )
    private Conta conta;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal valor;

    @Column(name = "data_recebimento", nullable = false)
    private LocalDate dataRecebimento;

    @Column(columnDefinition = "TEXT")
    private String observacoes;

    @Column(name = "valor_previsto_anterior", precision = 19, scale = 2)
    private BigDecimal valorPrevistoAnterior;

    @Column(name = "valor_previsto_posterior", precision = 19, scale = 2)
    private BigDecimal valorPrevistoPosterior;

    @Column(name = "valor_excedente", nullable = false, precision = 19, scale = 2, columnDefinition = "numeric(19,2) default 0.00")
    private BigDecimal valorExcedente = BigDecimal.ZERO;

    @Version
    @Column(name = "versao", columnDefinition = "bigint default 0", nullable = false)
    private Long versao = 0L;

    public BigDecimal getValorExcedenteSeguro() {
        return this.valorExcedente != null ? this.valorExcedente : BigDecimal.ZERO;
    }
}
