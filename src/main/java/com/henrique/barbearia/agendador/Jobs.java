package com.henrique.barbearia.agendador;

import com.henrique.barbearia.core.barbearia.Barbearia;
import com.henrique.barbearia.core.barbearia.BarbeariaRepository;
import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.mensageria.conversa.ConversaService;
import java.time.Clock;
import java.time.Duration;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Roda cada tarefa para todas as barbearias ativas. O erro de uma não atrapalha as outras. */
@Slf4j
@Component
@RequiredArgsConstructor
public class Jobs {

    @Configuration
    @EnableScheduling
    @ConditionalOnProperty(name = "app.agendador.ativo", havingValue = "true")
    static class Ativacao {
    }

    private final BarbeariaRepository barbearias;
    private final LembreteService lembretes;
    private final ReativacaoService reativacao;
    private final ConversaService conversas;
    private final Clock clock;

    @Scheduled(cron = "0 */15 * * * *")
    public void lembrar() {
        emCadaBarbearia("lembrete", b -> lembretes.enviarPendentes());
    }

    @Scheduled(cron = "0 0 10 * * *", zone = "${app.fuso-horario}")
    public void reativar() {
        emCadaBarbearia("reativação", b -> reativacao.convidarSumidos());
    }

    @Scheduled(cron = "0 5/15 * * * *")
    public void retomarConversas() {
        emCadaBarbearia("retomada de conversas", b -> conversas.retomarParadas(
                clock.instant().minus(Duration.ofHours(b.getHorasPausaHumano()))));
    }

    private void emCadaBarbearia(String tarefa, Consumer<Barbearia> acao) {
        for (var barbearia : barbearias.findByAtivoTrueOrderById()) {
            try {
                TenantContext.executarComo(barbearia.getId(), () -> acao.accept(barbearia));
            } catch (RuntimeException e) {
                log.error("Barbearia {}: falha em {}", barbearia.getId(), tarefa, e);
            }
        }
    }
}
