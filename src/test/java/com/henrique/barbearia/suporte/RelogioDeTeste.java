package com.henrique.barbearia.suporte;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Relógio que só anda quando o teste manda. */
public class RelogioDeTeste extends Clock {

    public static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    /** Segunda-feira, uma hora antes de a barbearia abrir. */
    public static final LocalDateTime INICIO = LocalDateTime.of(2026, 3, 2, 8, 0);

    private volatile Instant agora = INICIO.atZone(FUSO).toInstant();

    public void irPara(LocalDateTime momento) {
        agora = momento.atZone(FUSO).toInstant();
    }

    public void avancar(Duration tempo) {
        agora = agora.plus(tempo);
    }

    @Override
    public Instant instant() {
        return agora;
    }

    @Override
    public ZoneId getZone() {
        return ZoneId.of("UTC");
    }

    @Override
    public Clock withZone(ZoneId fuso) {
        return Clock.fixed(agora, fuso);
    }
}
