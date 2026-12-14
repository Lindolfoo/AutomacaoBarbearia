package com.henrique.barbearia.agenda;

import com.henrique.barbearia.core.tenant.EntidadeDoTenant;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Período em que o profissional não atende: folga, compromisso, feriado. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BloqueioAgenda extends EntidadeDoTenant {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Profissional profissional;
    private Instant inicio;
    private Instant fim;
    private String motivo;
    /** Feito para todos de uma vez; só o dono remove. */
    private boolean geral;

    BloqueioAgenda(Profissional profissional, Intervalo periodo, String motivo, boolean geral) {
        this.profissional = profissional;
        this.inicio = periodo.inicio();
        this.fim = periodo.fim();
        this.motivo = motivo;
        this.geral = geral;
    }
}
