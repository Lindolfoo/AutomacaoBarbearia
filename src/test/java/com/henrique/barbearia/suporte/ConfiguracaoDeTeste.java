package com.henrique.barbearia.suporte;

import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@TestConfiguration(proxyBeanMethods = false)
class ConfiguracaoDeTeste {

    /** Tarefas aceitas pela fila de mensagens e ainda não terminadas. */
    static final AtomicInteger TAREFAS_PENDENTES = new AtomicInteger();

    @Bean
    @Primary
    RelogioDeTeste relogioDeTeste() {
        return new RelogioDeTeste();
    }

    @Bean
    ProvedorFalso provedorFalso() {
        return new ProvedorFalso();
    }

    @Bean
    CorreioFalso correioFalso() {
        return new CorreioFalso();
    }

    /** Conta as tarefas do executor real, para o teste saber quando tudo que é assíncrono já terminou. */
    @Bean
    static BeanPostProcessor contadorDeTarefas() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessBeforeInitialization(Object bean, String nome) {
                if (bean instanceof ThreadPoolTaskExecutor executor) {
                    executor.setTaskDecorator(tarefa -> {
                        TAREFAS_PENDENTES.incrementAndGet();
                        return () -> {
                            try {
                                tarefa.run();
                            } finally {
                                TAREFAS_PENDENTES.decrementAndGet();
                            }
                        };
                    });
                }
                return bean;
            }
        };
    }
}
