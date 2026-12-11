package com.henrique.barbearia.core.barbearia;

import com.henrique.barbearia.shared.RegraDeNegocioException;
import java.time.LocalTime;
import java.util.Optional;

/** Horas de trabalho de um dia, com intervalo opcional (os dois campos nulos). */
public record Expediente(LocalTime abre, LocalTime fecha, LocalTime intervaloInicio, LocalTime intervaloFim) {

    public Expediente {
        if (abre == null || fecha == null || !abre.isBefore(fecha)) {
            throw new RegraDeNegocioException("O horário de abrir deve ser antes do de fechar.");
        }
        if ((intervaloInicio == null) != (intervaloFim == null)) {
            throw new RegraDeNegocioException("Preencha o início e o fim do intervalo, ou deixe os dois em branco.");
        }
        if (intervaloInicio != null && !(abre.isBefore(intervaloInicio)
                && intervaloInicio.isBefore(intervaloFim) && intervaloFim.isBefore(fecha))) {
            throw new RegraDeNegocioException("O intervalo precisa ficar dentro do expediente.");
        }
    }

    /**
     * Horário do profissional limitado às portas abertas: ninguém atende antes de abrir nem depois de fechar.
     * O intervalo que vale é o dele, não o da barbearia. Vazio se os dois não se encontram.
     */
    public Optional<Expediente> dentroDe(Expediente barbearia) {
        var de = abre.isAfter(barbearia.abre) ? abre : barbearia.abre;
        var ate = fecha.isBefore(barbearia.fecha) ? fecha : barbearia.fecha;
        var pausaDe = intervaloInicio;
        var pausaAte = intervaloFim;
        // O corte pode cair no meio do intervalo: aí ele deixa de existir e o dia começa ou termina junto com ele.
        if (pausaDe != null && !pausaDe.isAfter(de)) {
            de = pausaAte.isAfter(de) ? pausaAte : de;
            pausaDe = pausaAte = null;
        } else if (pausaDe != null && !pausaAte.isBefore(ate)) {
            ate = pausaDe.isBefore(ate) ? pausaDe : ate;
            pausaDe = pausaAte = null;
        }
        return de.isBefore(ate) ? Optional.of(new Expediente(de, ate, pausaDe, pausaAte)) : Optional.empty();
    }
}
