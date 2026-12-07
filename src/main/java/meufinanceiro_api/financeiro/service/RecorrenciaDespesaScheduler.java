package meufinanceiro_api.financeiro.service;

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
public class RecorrenciaDespesaScheduler {

    private final RecorrenciaDespesaService recorrenciaDespesaService;

    @Value("${app.recorrencias.executar-ao-iniciar:true}")
    private boolean executarAoIniciar;

    @EventListener(ApplicationReadyEvent.class)
    public void executarNaInicializacao() {
        if (!executarAoIniciar) {
            return;
        }
        executarRotina("inicialização da aplicação");
    }

    @Scheduled(cron = "${app.recorrencias.cron:0 0 1 * * *}", zone = "America/Sao_Paulo")
    public void executarPeriodicamente() {
        executarRotina("agendamento automático");
    }

    private void executarRotina(String origem) {
        try {
            int gerados = recorrenciaDespesaService.renovarJanelasAtivas();
            if (gerados > 0) {
                log.info("Rotina de recorrências ({}) gerou {} novo(s) lançamento(s) na janela de planejamento.",
                        origem, gerados);
            }
        } catch (Exception ex) {
            log.error("Erro ao executar rotina de renovação de despesas fixas ({}).", origem, ex);
        }
    }
}
