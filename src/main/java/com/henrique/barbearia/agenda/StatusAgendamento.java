package com.henrique.barbearia.agenda;

import java.util.Set;

public enum StatusAgendamento {
    AGENDADO("Agendado"),
    CONFIRMADO("Confirmado"),
    CANCELADO("Cancelado"),
    FALTOU("Faltou"),
    CONCLUIDO("Concluído");

    /** Atendimento que ainda vai acontecer. */
    public static final Set<StatusAgendamento> PENDENTES = Set.of(AGENDADO, CONFIRMADO);

    private final String rotulo;

    StatusAgendamento(String rotulo) {
        this.rotulo = rotulo;
    }

    public String rotulo() {
        return rotulo;
    }
}
