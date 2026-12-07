package meufinanceiro_api.financeiro.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "recorrencias_despesa_excecoes", uniqueConstraints = {
        @UniqueConstraint(
                name = "uk_recorrencia_excecao_competencia",
                columnNames = {"recorrencia_id", "competencia_mensal"}
        )
})
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor
public class RecorrenciaDespesaExcecao {

    @EqualsAndHashCode.Include
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "recorrencia_id", nullable = false)
    private Long recorrenciaId;

    @Column(name = "competencia_mensal", nullable = false, length = 7)
    private String competenciaMensal;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private LocalDateTime criadoEm;

    public RecorrenciaDespesaExcecao(Long recorrenciaId, String competenciaMensal) {
        this.recorrenciaId = recorrenciaId;
        this.competenciaMensal = competenciaMensal;
        this.criadoEm = LocalDateTime.now();
    }

    @PrePersist
    protected void onCreate() {
        if (this.criadoEm == null) {
            this.criadoEm = LocalDateTime.now();
        }
    }
}
