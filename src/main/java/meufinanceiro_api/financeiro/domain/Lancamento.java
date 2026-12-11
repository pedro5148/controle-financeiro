package meufinanceiro_api.financeiro.domain;

import jakarta.persistence.*;
import lombok.*;
import meufinanceiro_api.financeiro.enums.StatusLancamento;
import meufinanceiro_api.financeiro.enums.TipoAjusteLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.enums.TipoRecorrencia;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

@Entity
@Table(name = "lancamentos", uniqueConstraints = {
        @UniqueConstraint(
                name = "uk_lancamentos_recorrencia_competencia",
                columnNames = {"recorrencia_id", "competencia_mensal"}
        )
})
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor
public class Lancamento {

    @EqualsAndHashCode.Include
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TipoLancamento tipo;

    @Column(nullable = false, length = 100)
    private String descricao;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal valor;

    @Column(name = "valor_original", precision = 19, scale = 2)
    private BigDecimal valorOriginal;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_ajuste")
    private TipoAjusteLancamento tipoAjuste;

    @Column(name = "valor_ajuste", precision = 19, scale = 2)
    private BigDecimal valorAjuste;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "conta_id",
            //nullable = false,
            foreignKey = @ForeignKey(name = "fk_lancamentos_conta_id"))
    private Conta conta;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "conta_destino_id",
            foreignKey = @ForeignKey(name = "fk_lancamentos_conta_destino_id"))
    private Conta contaDestino; // Apenas para transferências

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "categoria_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_lancamentos_categoria_id"))
    private Categoria categoria;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "subcategoria_id",
            foreignKey = @ForeignKey(name = "fk_lancamentos_subcategoria_id"))
    private Subcategoria subcategoria;

    @Column(name = "data_lancamento", nullable = false)
    private LocalDate dataLancamento;

    @Column(name = "data_vencimento", nullable = false)
    private LocalDate dataVencimento;

    @Column(name = "data_efetivacao")
    private LocalDate dataEfetivacao;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatusLancamento status;

    @Column(columnDefinition = "TEXT")
    private String observacoes;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_recorrencia", nullable = false)
    private TipoRecorrencia tipoRecorrencia = TipoRecorrencia.NENHUMA;

    @Column(name = "parcela_atual")
    private Integer parcelaAtual;

    @Column(name = "total_parcelas")
    private Integer totalParcelas;

    @Column(name = "grupo_parcelamento_id")
    private Long grupoParcelamentoId;

    @Column(name = "recorrencia_id")
    private Long recorrenciaId;

    @Column(name = "competencia_mensal", length = 7)
    private String competenciaMensal;

    @Column(name = "cartao_credito_id")
    private Long cartaoCreditoId;

    @Column(name = "documento_fiscal_id")
    private Long documentoFiscalId;

    @Column(name = "fatura_id")
    private Long faturaId;

    @Column(name = "pagamento_fatura_id")
    private Long pagamentoFaturaId;

    @Column(name = "valor_recebido", nullable = false, precision = 19, scale = 2, columnDefinition = "numeric(19,2) default 0.00")
    private BigDecimal valorRecebido = BigDecimal.ZERO;

    @Version
    @Column(name = "versao", columnDefinition = "bigint default 0")
    private Long versao = 0L;

    public boolean possuiRecebimentosRegistrados() {
        return getValorRecebidoSeguro().compareTo(BigDecimal.ZERO) > 0;
    }

    public BigDecimal getValorRecebidoSeguro() {
        return this.valorRecebido != null ? this.valorRecebido : BigDecimal.ZERO;
    }

    public BigDecimal getValorRecebidoExibicao() {
        if (this.tipo != TipoLancamento.RECEITA) {
            return null;
        }
        if (this.status == StatusLancamento.EFETIVADO && !possuiRecebimentosRegistrados()) {
            return this.valor != null ? this.valor : BigDecimal.ZERO;
        }
        return getValorRecebidoSeguro();
    }

    public BigDecimal getSaldoRestante() {
        if (this.tipo != TipoLancamento.RECEITA) {
            return null;
        }
        if (this.status == StatusLancamento.EFETIVADO) {
            return BigDecimal.ZERO;
        }
        BigDecimal total = this.valor != null ? this.valor : BigDecimal.ZERO;
        BigDecimal restante = total.subtract(getValorRecebidoSeguro());
        return restante.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : restante;
    }

    public BigDecimal registrarRecebimento(BigDecimal valorRecebimento, LocalDate dataRecebimento) {
        return registrarRecebimento(valorRecebimento, dataRecebimento, false);
    }

    public BigDecimal registrarRecebimento(BigDecimal valorRecebimento, LocalDate dataRecebimento, boolean ajustarValorPrevisto) {
        if (this.tipo != TipoLancamento.RECEITA) {
            throw new RegraNegocioException("Recebimentos parciais são permitidos apenas para lançamentos do tipo RECEITA.");
        }
        if (this.status == StatusLancamento.EFETIVADO) {
            throw new RegraNegocioException("Esta receita já se encontra totalmente efetivada.");
        }
        BigDecimal restante = getSaldoRestante();
        if (restante == null || restante.compareTo(BigDecimal.ZERO) <= 0) {
            throw new RegraNegocioException("Não há saldo restante a receber nesta receita.");
        }
        if (valorRecebimento == null || valorRecebimento.compareTo(BigDecimal.ZERO) <= 0) {
            throw new RegraNegocioException("O valor do recebimento deve ser maior que zero.");
        }
        BigDecimal semZeros = valorRecebimento.stripTrailingZeros();
        if (semZeros.scale() > 2) {
            throw new RegraNegocioException("O valor do recebimento deve ter no máximo 2 casas decimais.");
        }
        BigDecimal valorNormalizado = semZeros.setScale(2, RoundingMode.UNNECESSARY);
        BigDecimal limiteMaximo = meufinanceiro_api.financeiro.service.LancamentoAjusteCalculator.LIMITE_MAXIMO_VALOR;
        if (valorNormalizado.compareTo(limiteMaximo) > 0) {
            throw new RegraNegocioException("O valor do recebimento não pode ultrapassar R$ 999.999.999.999,99.");
        }

        BigDecimal excedente = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        if (valorNormalizado.compareTo(restante) > 0) {
            excedente = valorNormalizado.subtract(restante).setScale(2, RoundingMode.UNNECESSARY);
            if (!ajustarValorPrevisto) {
                throw new RegraNegocioException(
                        String.format(
                                "O valor do recebimento (R$ %s) excede o saldo restante da receita (R$ %s) em R$ %s. Para prosseguir e aumentar o valor previsto, informe ajustarValorPrevisto=true.",
                                valorNormalizado, restante, excedente)
                );
            }
            BigDecimal novoValorTotal = (this.valor != null ? this.valor : BigDecimal.ZERO).add(excedente);
            if (novoValorTotal.compareTo(limiteMaximo) > 0) {
                throw new RegraNegocioException("O novo valor previsto da receita não pode ultrapassar R$ 999.999.999.999,99.");
            }
            this.valor = novoValorTotal;
        }

        this.valorRecebido = getValorRecebidoSeguro().add(valorNormalizado);

        if (getSaldoRestante().compareTo(BigDecimal.ZERO) == 0) {
            this.status = StatusLancamento.EFETIVADO;
            this.dataEfetivacao = dataRecebimento;
        } else {
            this.status = StatusLancamento.PENDENTE;
            this.dataEfetivacao = null;
        }
        return excedente;
    }

    public void estornarRecebimento(BigDecimal valorEstornado) {
        estornarRecebimento(valorEstornado, BigDecimal.ZERO);
    }

    public void estornarRecebimento(BigDecimal valorEstornado, BigDecimal valorExcedente) {
        if (this.tipo != TipoLancamento.RECEITA) {
            throw new RegraNegocioException("Estorno de recebimento é permitido apenas para lançamentos do tipo RECEITA.");
        }
        BigDecimal novoValorRecebido = getValorRecebidoSeguro().subtract(valorEstornado);
        this.valorRecebido = novoValorRecebido.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : novoValorRecebido;

        if (valorExcedente != null && valorExcedente.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal valorAtual = this.valor != null ? this.valor : BigDecimal.ZERO;
            BigDecimal novoValorTotal = valorAtual.subtract(valorExcedente);
            if (novoValorTotal.compareTo(this.valorRecebido) < 0 || novoValorTotal.compareTo(BigDecimal.ZERO) <= 0) {
                throw new RegraNegocioException(
                        "Não é possível desfazer o acréscimo do recebimento pois o valor previsto resultante ficaria incompatível com o total já recebido.");
            }
            this.valor = novoValorTotal;
        }

        BigDecimal total = this.valor != null ? this.valor : BigDecimal.ZERO;
        if (this.status == StatusLancamento.EFETIVADO && total.subtract(this.valorRecebido).compareTo(BigDecimal.ZERO) > 0) {
            this.status = StatusLancamento.PENDENTE;
            this.dataEfetivacao = null;
        }
    }

}
