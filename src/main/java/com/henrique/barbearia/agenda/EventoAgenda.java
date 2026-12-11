package com.henrique.barbearia.agenda;

import com.henrique.barbearia.core.tenant.EntidadeDoTenant;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Registro do que aconteceu com um horário: alimenta os avisos e o resumo da semana. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EventoAgenda extends EntidadeDoTenant {

    public enum Tipo { LEMBRETE_ENVIADO, MARCADO_PELO_CLIENTE, REMARCADO, CANCELADO_PELO_CLIENTE }

    private long agendamentoId;
    @Enumerated(EnumType.STRING)
    private Tipo tipo;
    private Instant ocorridoEm;
    /** Início do atendimento quando isto aconteceu. */
    private Instant horario;
    private long profissionalId;
    /** Quem perdeu o horário numa remarcação; nulo se não trocou de profissional. */
    private Long profissionalAnteriorId;

    EventoAgenda(Agendamento agendamento, Tipo tipo, Long profissionalAnteriorId, Instant ocorridoEm) {
        this.agendamentoId = agendamento.getId();
        this.horario = agendamento.getInicio();
        this.profissionalId = agendamento.getProfissional().getId();
        this.profissionalAnteriorId = profissionalAnteriorId;
        this.tipo = tipo;
        this.ocorridoEm = ocorridoEm;
    }
}
