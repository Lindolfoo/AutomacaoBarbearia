package com.henrique.barbearia.core.barbearia;

import com.henrique.barbearia.core.tenant.EntidadeDoTenant;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.DayOfWeek;
import java.time.LocalTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Expediente de um dia da semana, com intervalo opcional (almoço). Dia sem registro = fechado. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class HorarioFuncionamento extends EntidadeDoTenant {

    @Enumerated(EnumType.STRING)
    private DayOfWeek diaSemana;
    private LocalTime abre;
    private LocalTime fecha;
    private LocalTime intervaloInicio;
    private LocalTime intervaloFim;

    public HorarioFuncionamento(DayOfWeek diaSemana, LocalTime abre, LocalTime fecha,
                                LocalTime intervaloInicio, LocalTime intervaloFim) {
        this.diaSemana = diaSemana;
        alterar(abre, fecha, intervaloInicio, intervaloFim);
    }

    public final void alterar(LocalTime abre, LocalTime fecha, LocalTime intervaloInicio, LocalTime intervaloFim) {
        new Expediente(abre, fecha, intervaloInicio, intervaloFim); // valida
        this.abre = abre;
        this.fecha = fecha;
        this.intervaloInicio = intervaloInicio;
        this.intervaloFim = intervaloFim;
    }

    Expediente expediente() {
        return new Expediente(abre, fecha, intervaloInicio, intervaloFim);
    }
}
