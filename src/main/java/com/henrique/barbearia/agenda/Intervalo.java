package com.henrique.barbearia.agenda;

import java.time.Duration;
import java.time.Instant;

/** Período semiaberto: inclui o início e exclui o fim, então 9h–10h e 10h–11h não se sobrepõem. */
public record Intervalo(Instant inicio, Instant fim) {

    public Intervalo {
        if (!inicio.isBefore(fim)) {
            throw new IllegalArgumentException("O início deve ser antes do fim");
        }
    }

    public static Intervalo de(Instant inicio, Duration duracao) {
        return new Intervalo(inicio, inicio.plus(duracao));
    }

    public boolean sobrepoe(Intervalo outro) {
        return inicio.isBefore(outro.fim) && outro.inicio.isBefore(fim);
    }
}
