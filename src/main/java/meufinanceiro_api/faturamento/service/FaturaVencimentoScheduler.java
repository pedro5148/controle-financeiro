package meufinanceiro_api.faturamento.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class FaturaVencimentoScheduler {

    private final FaturaService faturaService;

    @Value("${app.faturas.vencimento.executar-ao-iniciar:true}")
    private boolean executarAoIniciar;

    @EventListener(ApplicationReadyEvent.class)
    public void executarNaInicializacao() {
        if (!executarAoIniciar) {
            return;
        }
        executarRotina("inicialização da aplicação");
    }

    @Scheduled(cron = "${app.faturas.vencimento.cron:0 5 0 * * *}", zone = "America/Sao_Paulo")
    public void executarPeriodicamente() {
        executarRotina("agendamento automático");
    }

    private void executarRotina(String origem) {
        try {
            int atualizadas = faturaService.atualizarFaturasVencidas();
            if (atualizadas > 0) {
                log.info("Rotina de vencimento de faturas ({}) marcou {} fatura(s) fechada(s) como VENCIDA.",
                        origem, atualizadas);
            }
        } catch (Exception ex) {
            log.error("Erro ao executar rotina de atualização de faturas vencidas ({}).", origem, ex);
        }
    }
}
