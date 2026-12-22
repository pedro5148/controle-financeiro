package meufinanceiro_api.faturamento.domain;

import jakarta.persistence.*;
import lombok.*;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;

@Entity
@Table(name = "cartoes_credito")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor
public class CartaoCredito {

    private static final DateTimeFormatter MES_ANO_FORMATTER = DateTimeFormatter.ofPattern("MM/yyyy");

    @EqualsAndHashCode.Include
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100, unique = true)
    private String nome;

    @Column(name = "limite_total", nullable = false, precision = 19, scale = 2)
    private BigDecimal limiteTotal;

    @Column(name = "dia_fechamento", nullable = false)
    private Integer diaFechamento;

    @Column(name = "dia_vencimento", nullable = false)
    private Integer diaVencimento;

    @Column(name = "conta_padrao_id", nullable = false)
    private Long contaPadraoId;

    @Column(length = 50)
    private String bandeira;

    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean principal = false;

    @Column(name = "ativo", columnDefinition = "boolean default true", nullable = false)
    private boolean ativo = true;

    @Version
    @Column(name = "versao", columnDefinition = "bigint default 0")
    private Long versao = 0L;

    public BigDecimal calcularLimiteDisponivel(BigDecimal limiteUtilizado) {
        BigDecimal total = (this.limiteTotal != null) ? this.limiteTotal : BigDecimal.ZERO;
        BigDecimal utilizado = (limiteUtilizado != null) ? limiteUtilizado : BigDecimal.ZERO;
        return total.subtract(utilizado);
    }

    public void validarAtivoParaLancamento() {
        if (!this.ativo) {
            throw new RegraNegocioException("Não é possível realizar lançamentos em um cartão de crédito inativo.");
        }
    }

    public void validarLimiteDisponivel(BigDecimal limiteUtilizado, BigDecimal valorAdicional) {
        if (valorAdicional == null || valorAdicional.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        BigDecimal disponivel = calcularLimiteDisponivel(limiteUtilizado);
        if (valorAdicional.compareTo(disponivel) > 0) {
            throw new RegraNegocioException(
                    String.format("Limite insuficiente no cartão '%s'. Limite disponível: R$ %s, valor da compra: R$ %s.",
                            this.nome, disponivel, valorAdicional)
            );
        }
    }

    public void configurarEstadoInicial(boolean principal, boolean ativo) {
        if (principal && !ativo) {
            throw new RegraNegocioException("Não é possível cadastrar um cartão de crédito principal como inativo.");
        }
        this.principal = principal;
        this.ativo = ativo;
    }

    public void atualizarPrincipal(boolean novoPrincipal) {
        if (this.principal && !novoPrincipal) {
            throw new RegraNegocioException("Não é possível desmarcar o cartão principal. Defina outro cartão como principal para transferir essa configuração.");
        }
        this.principal = novoPrincipal;
    }

    public void validarInvariantesEstado() {
        if (this.principal && !this.ativo) {
            throw new RegraNegocioException("Não é possível definir um cartão de crédito inativo como principal.");
        }
    }

    public void atualizarAtivo(boolean novoAtivo) {
        if (!novoAtivo) {
            inativar();
        } else {
            ativar();
        }
    }

    public void inativar() {
        if (this.principal) {
            throw new RegraNegocioException("Não é possível inativar o cartão principal. Defina outro cartão como principal antes de inativá-lo.");
        }
        this.ativo = false;
    }

    public void ativar() {
        this.ativo = true;
    }

    public void validarExclusao() {
        if (this.principal) {
            throw new RegraNegocioException("Não é possível excluir o cartão principal. Defina outro cartão como principal antes de excluí-lo.");
        }
    }

    /**
     * Calcula a competência (YearMonth de vencimento) da fatura base para uma compra realizada na data informada.
     */
    public YearMonth calcularCompetenciaFatura(LocalDate dataCompra) {
        YearMonth ymCompra = YearMonth.from(dataCompra);
        LocalDate dataFechamentoNoMes = ymCompra.atDay(Math.min(this.diaFechamento, ymCompra.lengthOfMonth()));

        YearMonth ymFechamento = dataCompra.isBefore(dataFechamentoNoMes)
                ? ymCompra
                : ymCompra.plusMonths(1);

        return (this.diaVencimento <= this.diaFechamento)
                ? ymFechamento.plusMonths(1)
                : ymFechamento;
    }

    public LocalDate calcularDataVencimento(YearMonth competenciaVencimento) {
        return competenciaVencimento.atDay(Math.min(this.diaVencimento, competenciaVencimento.lengthOfMonth()));
    }

    public LocalDate calcularDataFechamento(YearMonth competenciaVencimento) {
        YearMonth ymFechamento = (this.diaVencimento <= this.diaFechamento)
                ? competenciaVencimento.minusMonths(1)
                : competenciaVencimento;
        return ymFechamento.atDay(Math.min(this.diaFechamento, ymFechamento.lengthOfMonth()));
    }

    public static String formatarMesAno(YearMonth competencia) {
        return competencia.format(MES_ANO_FORMATTER);
    }

    public static YearMonth parseMesAno(String mesAno) {
        return YearMonth.parse(mesAno, MES_ANO_FORMATTER);
    }
}