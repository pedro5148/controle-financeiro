package meufinanceiro_api.financeiro.service;

import meufinanceiro_api.financeiro.domain.Lancamento;
import meufinanceiro_api.financeiro.enums.TipoAjusteLancamento;
import meufinanceiro_api.financeiro.enums.TipoLancamento;
import meufinanceiro_api.financeiro.exception.RegraNegocioException;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class LancamentoAjusteCalculator {

    public static final BigDecimal LIMITE_MAXIMO_VALOR = new BigDecimal("999999999999.99");
    public static final BigDecimal ZERO_MONETARIO = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);

    private LancamentoAjusteCalculator() {
    }

    public static void aplicarAjuste(
            Lancamento lancamento,
            TipoLancamento tipo,
            Long cartaoCreditoId,
            BigDecimal valorInformado,
            BigDecimal valorOriginalInformado,
            TipoAjusteLancamento tipoAjusteInformado,
            BigDecimal valorAjusteInformado) {

        BigDecimal valorNormalizado = normalizarEscalaMonetaria(valorInformado, "O valor");
        BigDecimal valorOriginalNormalizado = normalizarEscalaMonetaria(valorOriginalInformado, "O valor original");
        BigDecimal valorAjusteNormalizado = normalizarEscalaMonetaria(valorAjusteInformado, "O valor do ajuste");

        boolean despesaForaCartao = (tipo == TipoLancamento.DESPESA && cartaoCreditoId == null);

        if (!despesaForaCartao) {
            boolean temTipoAjusteAtivo = tipoAjusteInformado != null
                    && tipoAjusteInformado != TipoAjusteLancamento.NENHUM;
            boolean temValorAjusteDiferenteDeZero = valorAjusteNormalizado != null
                    && valorAjusteNormalizado.compareTo(BigDecimal.ZERO) != 0;

            if (temTipoAjusteAtivo || temValorAjusteDiferenteDeZero) {
                throw new RegraNegocioException(
                        "Ajuste de desconto ou encargo é permitido apenas para despesas fora do cartão de crédito.");
            }

            validarValorPositivoDentroDoLimite(valorNormalizado, "O valor");
            lancamento.setValor(valorNormalizado);
            lancamento.setValorOriginal(null);
            lancamento.setTipoAjuste(null);
            lancamento.setValorAjuste(null);
            return;
        }

        if (valorAjusteNormalizado != null && valorAjusteNormalizado.compareTo(BigDecimal.ZERO) < 0) {
            throw new RegraNegocioException("O valor do ajuste não pode ser negativo.");
        }

        TipoAjusteLancamento tipoAjuste = (tipoAjusteInformado != null)
                ? tipoAjusteInformado
                : TipoAjusteLancamento.NENHUM;

        BigDecimal valorOriginal;
        if (valorOriginalNormalizado != null) {
            valorOriginal = valorOriginalNormalizado;
        } else {
            boolean temAjustePositivo = tipoAjuste != TipoAjusteLancamento.NENHUM
                    && valorAjusteNormalizado != null
                    && valorAjusteNormalizado.compareTo(BigDecimal.ZERO) > 0;
            if (temAjustePositivo) {
                throw new RegraNegocioException("O valor original é obrigatório quando houver desconto ou encargo.");
            }
            valorOriginal = valorNormalizado;
        }

        validarValorPositivoDentroDoLimite(valorOriginal, "O valor original");

        TipoAjusteLancamento tipoAjusteFinal;
        BigDecimal valorAjusteFinal;
        BigDecimal valorFinal;

        if (tipoAjuste == TipoAjusteLancamento.NENHUM
                || valorAjusteNormalizado == null
                || valorAjusteNormalizado.compareTo(BigDecimal.ZERO) == 0) {
            tipoAjusteFinal = TipoAjusteLancamento.NENHUM;
            valorAjusteFinal = ZERO_MONETARIO;
            valorFinal = valorOriginal;
        } else {
            if (valorAjusteNormalizado.compareTo(LIMITE_MAXIMO_VALOR) > 0) {
                throw new RegraNegocioException("O valor do ajuste não pode ultrapassar R$ 999.999.999.999,99.");
            }

            tipoAjusteFinal = tipoAjuste;
            valorAjusteFinal = valorAjusteNormalizado;

            if (tipoAjuste == TipoAjusteLancamento.DESCONTO) {
                if (valorAjusteFinal.compareTo(valorOriginal) >= 0) {
                    throw new RegraNegocioException("O desconto deve ser menor que o valor original.");
                }
                valorFinal = valorOriginal.subtract(valorAjusteFinal);
            } else {
                valorFinal = valorOriginal.add(valorAjusteFinal);
                if (valorFinal.compareTo(LIMITE_MAXIMO_VALOR) > 0) {
                    throw new RegraNegocioException("O valor total não pode ultrapassar R$ 999.999.999.999,99.");
                }
            }
        }

        validarValorPositivoDentroDoLimite(valorFinal, "O valor total");

        lancamento.setValorOriginal(valorOriginal);
        lancamento.setTipoAjuste(tipoAjusteFinal);
        lancamento.setValorAjuste(valorAjusteFinal);
        lancamento.setValor(valorFinal);
    }

    public static BigDecimal validarENormalizarValor(BigDecimal valorInformado) {
        BigDecimal valorNormalizado = normalizarEscalaMonetaria(valorInformado, "O valor");
        validarValorPositivoDentroDoLimite(valorNormalizado, "O valor");
        return valorNormalizado;
    }

    public static BigDecimal validarValorParaConversaoCartao(
            BigDecimal valorInformado,
            BigDecimal valorOriginalInformado,
            TipoAjusteLancamento tipoAjusteInformado,
            BigDecimal valorAjusteInformado) {

        BigDecimal valorNormalizado = normalizarEscalaMonetaria(valorInformado, "O valor");
        BigDecimal valorOriginalNormalizado = normalizarEscalaMonetaria(valorOriginalInformado, "O valor original");
        BigDecimal valorAjusteNormalizado = normalizarEscalaMonetaria(valorAjusteInformado, "O valor do ajuste");

        boolean temTipoAjusteAtivo = tipoAjusteInformado != null
                && tipoAjusteInformado != TipoAjusteLancamento.NENHUM;
        boolean temValorAjusteDiferenteDeZero = valorAjusteNormalizado != null
                && valorAjusteNormalizado.compareTo(BigDecimal.ZERO) != 0;

        if (temTipoAjusteAtivo || temValorAjusteDiferenteDeZero) {
            throw new RegraNegocioException(
                    "Lançamentos no cartão de crédito não suportam desconto ou encargo. Remova o ajuste e informe o valor final da compra para converter.");
        }

        validarValorPositivoDentroDoLimite(valorNormalizado, "O valor");

        if (valorOriginalNormalizado != null && valorOriginalNormalizado.compareTo(valorNormalizado) != 0) {
            throw new RegraNegocioException(
                    "Não é permitido informar valor original diferente do valor final ao converter para cartão de crédito. Informe o valor final desejado sem desconto ou encargo.");
        }

        return valorNormalizado;
    }

    public static void aplicarAtualizacaoExclusivaValor(Lancamento lancamento, BigDecimal novoValorInformado) {
        BigDecimal novoValor = validarENormalizarValor(novoValorInformado);

        boolean despesaForaCartao = lancamento.getTipo() == TipoLancamento.DESPESA
                && lancamento.getCartaoCreditoId() == null;

        if (!despesaForaCartao) {
            lancamento.setValor(novoValor);
            return;
        }

        TipoAjusteLancamento tipoAjuste = lancamento.getTipoAjuste();
        BigDecimal valorAjuste = lancamento.getValorAjuste();
        boolean possuiAjusteAtivo = (tipoAjuste == TipoAjusteLancamento.DESCONTO
                || tipoAjuste == TipoAjusteLancamento.ENCARGO)
                && valorAjuste != null
                && valorAjuste.compareTo(BigDecimal.ZERO) > 0;

        if (possuiAjusteAtivo) {
            BigDecimal valorAjusteNormalizado = normalizarEscalaMonetaria(valorAjuste, "O valor do ajuste");
            BigDecimal novoValorOriginal;

            if (tipoAjuste == TipoAjusteLancamento.DESCONTO) {
                novoValorOriginal = novoValor.add(valorAjusteNormalizado);
            } else {
                novoValorOriginal = novoValor.subtract(valorAjusteNormalizado);
                if (novoValorOriginal.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new RegraNegocioException(
                            "O novo valor deve ser maior que o encargo existente para manter o valor original maior que zero.");
                }
            }

            validarValorPositivoDentroDoLimite(novoValorOriginal, "O valor original");

            lancamento.setValorOriginal(novoValorOriginal);
            lancamento.setTipoAjuste(tipoAjuste);
            lancamento.setValorAjuste(valorAjusteNormalizado);
            lancamento.setValor(novoValor);
            return;
        }

        lancamento.setValor(novoValor);
        if (possuiMetadadosAjuste(lancamento)) {
            lancamento.setValorOriginal(novoValor);
            lancamento.setTipoAjuste(TipoAjusteLancamento.NENHUM);
            lancamento.setValorAjuste(ZERO_MONETARIO);
        }
    }

    public static void aplicarAlteracaoValorNaEfetivacao(Lancamento lancamento, BigDecimal novoValorInformado) {
        BigDecimal novoValor = normalizarEscalaMonetaria(novoValorInformado, "O valor");
        validarValorPositivoDentroDoLimite(novoValor, "O valor");

        boolean valorAlterado = lancamento.getValor() == null
                || novoValor.compareTo(lancamento.getValor()) != 0;

        lancamento.setValor(novoValor);

        if (valorAlterado
                && lancamento.getTipo() == TipoLancamento.DESPESA
                && lancamento.getCartaoCreditoId() == null
                && possuiMetadadosAjuste(lancamento)) {
            lancamento.setValorOriginal(novoValor);
            lancamento.setTipoAjuste(TipoAjusteLancamento.NENHUM);
            lancamento.setValorAjuste(ZERO_MONETARIO);
        }
    }

    private static boolean possuiMetadadosAjuste(Lancamento lancamento) {
        return lancamento.getValorOriginal() != null
                || lancamento.getTipoAjuste() != null
                || lancamento.getValorAjuste() != null;
    }

    private static BigDecimal normalizarEscalaMonetaria(BigDecimal valor, String nomeCampo) {
        if (valor == null) {
            return null;
        }
        BigDecimal semZeros = valor.stripTrailingZeros();
        if (semZeros.scale() > 2) {
            throw new RegraNegocioException(nomeCampo + " deve ter no máximo 2 casas decimais.");
        }
        return semZeros.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static void validarValorPositivoDentroDoLimite(BigDecimal valor, String nomeCampo) {
        if (valor == null || valor.compareTo(BigDecimal.ZERO) <= 0) {
            throw new RegraNegocioException(nomeCampo + " deve ser maior que zero.");
        }
        if (valor.compareTo(LIMITE_MAXIMO_VALOR) > 0) {
            throw new RegraNegocioException(nomeCampo + " não pode ultrapassar R$ 999.999.999.999,99.");
        }
    }
}
