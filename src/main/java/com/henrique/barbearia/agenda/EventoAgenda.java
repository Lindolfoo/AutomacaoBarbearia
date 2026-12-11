package com.henrique.barbearia.agenda;

import com.henrique.barbearia.core.tenant.EntidadeDoTenant;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Registro do que aconteceu com um horário, contado no resumo da semana. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EventoAgenda extends EntidadeDoTenant {

    public enum Tipo { LEMBRETE_ENVIADO, CANCELADO_PELO_CLIENTE, REMARCADO }

    private long agendamentoId;
    @Enumerated(EnumType.STRING)
    private Tipo tipo;
    private Instant ocorridoEm;

    EventoAgenda(long agendamentoId, Tipo tipo, Instant ocorridoEm) {
        this.agendamentoId = agendamentoId;
        this.tipo = tipo;
        this.ocorridoEm = ocorridoEm;
    }
}
