package com.henrique.barbearia.agenda;

import com.henrique.barbearia.core.barbearia.Expediente;
import com.henrique.barbearia.core.tenant.EntidadeDoTenant;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.DayOfWeek;
import java.time.LocalTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Dia de trabalho de quem não segue o horário da barbearia. Dia sem registro = folga. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class HorarioProfissional extends EntidadeDoTenant {

    private long profissionalId;
    @Enumerated(EnumType.STRING)
    private DayOfWeek diaSemana;
    private LocalTime abre;
    private LocalTime fecha;
    private LocalTime intervaloInicio;
    private LocalTime intervaloFim;

    HorarioProfissional(long profissionalId, DayOfWeek diaSemana, Expediente e) {
        this.profissionalId = profissionalId;
        this.diaSemana = diaSemana;
        this.abre = e.abre();
        this.fecha = e.fecha();
        this.intervaloInicio = e.intervaloInicio();
        this.intervaloFim = e.intervaloFim();
    }

    Expediente expediente() {
        return new Expediente(abre, fecha, intervaloInicio, intervaloFim);
    }
}
