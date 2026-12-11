package com.henrique.barbearia.core.tenant;

import java.util.function.Supplier;

/** Barbearia em nome da qual a thread atual está trabalhando. */
public final class TenantContext {

    private static final ThreadLocal<Long> ATUAL = new ThreadLocal<>();

    private TenantContext() {
    }

    public static Long atualOuNulo() {
        return ATUAL.get();
    }

    public static long atual() {
        Long id = ATUAL.get();
        if (id == null) {
            throw new IllegalStateException("Nenhuma barbearia definida no contexto");
        }
        return id;
    }

    /** Deve envolver a transação: o filtro do Hibernate lê o tenant durante as consultas. */
    public static <T> T executarComo(long barbeariaId, Supplier<T> acao) {
        Long anterior = ATUAL.get();
        ATUAL.set(barbeariaId);
        try {
            return acao.get();
        } finally {
            if (anterior == null) {
                ATUAL.remove();
            } else {
                ATUAL.set(anterior);
            }
        }
    }

    public static void executarComo(long barbeariaId, Runnable acao) {
        executarComo(barbeariaId, () -> {
            acao.run();
            return null;
        });
    }
}
