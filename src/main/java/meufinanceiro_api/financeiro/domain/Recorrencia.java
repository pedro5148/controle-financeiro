package meufinanceiro_api.financeiro.domain;

import jakarta.persistence.*;
import lombok.*;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;

@Entity
@Table(name = "recorrencias")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor
public class Recorrencia {

    @EqualsAndHashCode.Include
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo", nullable = false, length = 20, columnDefinition = "varchar(20) default 'DESPESA'")
    private TipoLancamento tipo = TipoLancamento.DESPESA;

    @Column(nullable = false, length = 100)
    private String descricao;

    @Column(name = "valor_mensal", nullable = false, precision = 19, scale = 2)
    private BigDecimal valorMensal;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "conta_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_recorrencias_conta_id"))
    private Conta conta;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "categoria_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_recorrencias_categoria_id"))
    private Categoria categoria;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "subcategoria_id",
            foreignKey = @ForeignKey(name = "fk_recorrencias_subcategoria_id"))
    private Subcategoria subcategoria;

    @Column(columnDefinition = "TEXT")
    private String observacoes;

    @Column(name = "primeiro_vencimento", nullable = false)
    private LocalDate primeiroVencimento;

    @Column(name = "dia_vencimento", nullable = false)
    private Integer diaVencimento;

    @Column(name = "ativo", columnDefinition = "boolean default true", nullable = false)
    private boolean ativo = true;

    @Column(name = "competencia_encerramento", length = 7)
    private String competenciaEncerramento;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private LocalDateTime criadoEm;

    @Column(name = "atualizado_em", nullable = false)
    private LocalDateTime atualizadoEm;

    @Version
    @Column(name = "versao", columnDefinition = "bigint default 0")
    private Long versao = 0L;

    @PrePersist
    protected void onCreate() {
        LocalDateTime agora = LocalDateTime.now();
        if (this.tipo == null) {
            this.tipo = TipoLancamento.DESPESA;
        }
        if (this.criadoEm == null) {
            this.criadoEm = agora;
        }
        this.atualizadoEm = agora;
    }

    @PreUpdate
    protected void onUpdate() {
        this.atualizadoEm = LocalDateTime.now();
    }

    public YearMonth getCompetenciaInicial() {
        if (this.primeiroVencimento == null) {
            throw new RegraNegocioException("O primeiro vencimento da recorrência é obrigatório.");
        }
        return YearMonth.from(this.primeiroVencimento);
    }

    public LocalDate calcularDataVencimento(YearMonth competencia) {
        return calcularDataVencimento(competencia, this.diaVencimento);
    }

    public static LocalDate calcularDataVencimento(YearMonth competencia, Integer diaVencimento) {
        if (competencia == null) {
            throw new RegraNegocioException("A competência mensal é obrigatória.");
        }
        if (diaVencimento == null || diaVencimento < 1 || diaVencimento > 31) {
            throw new RegraNegocioException("O dia de vencimento da recorrência deve estar entre 1 e 31.");
        }
        int diaAjustado = Math.min(diaVencimento, competencia.lengthOfMonth());
        return competencia.atDay(diaAjustado);
    }

    public static String formatarCompetencia(YearMonth competencia) {
        if (competencia == null) {
            throw new RegraNegocioException("A competência mensal é obrigatória.");
        }
        return competencia.toString();
    }

    public static YearMonth parseCompetencia(String competencia) {
        if (competencia == null || competencia.isBlank()) {
            throw new RegraNegocioException("A competência mensal é obrigatória (formato YYYY-MM).");
        }
        try {
            return YearMonth.parse(competencia.trim());
        } catch (DateTimeParseException ex) {
            throw new RegraNegocioException("Competência mensal inválida. Utilize o formato YYYY-MM.");
        }
    }
}
