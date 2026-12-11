package com.henrique.barbearia.shared;

import java.time.Clock;
import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableAsync
public class ConfiguracaoGeral {

    public static final String EXECUTOR_MENSAGENS = "executorMensagens";
    public static final String EXECUTOR_AVISOS = "executorAvisos";

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /**
     * Fila das mensagens recebidas e enviadas. Se encher, a tarefa é recusada e o webhook responde 503,
     * o que faz a Meta reenviar mais tarde. No desligamento, termina o que já foi aceito.
     */
    @Bean(EXECUTOR_MENSAGENS)
    @DependsOn(EXECUTOR_AVISOS)
    ThreadPoolTaskExecutor executorMensagens() {
        return executor("mensagens-", 8, 20);
    }

    /**
     * Confirmações e cancelamentos. Separado porque nasce do atendimento de uma mensagem: no desligamento, fecha
     * depois do outro, e um horário marcado no último instante ainda recebe a confirmação.
     */
    @Bean(EXECUTOR_AVISOS)
    ThreadPoolTaskExecutor executorAvisos() {
        return executor("avisos-", 4, 10);
    }

    private static ThreadPoolTaskExecutor executor(String nome, int threads, int segundosParaTerminar) {
        var executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(threads);
        executor.setMaxPoolSize(threads);
        executor.setQueueCapacity(1000);
        executor.setThreadNamePrefix(nome);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(segundosParaTerminar);
        return executor;
    }
}
