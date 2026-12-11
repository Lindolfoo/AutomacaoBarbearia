package com.henrique.barbearia.agenda;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/** Horários livres = expediente menos agendamentos e bloqueios. Sem banco e sem Spring. */
public final class CalculadoraDisponibilidade {

    private CalculadoraDisponibilidade() {
    }

    /**
     * @param turnos   períodos de trabalho do dia (o almoço separa dois turnos)
     * @param duracao  duração do serviço, que precisa caber inteira no turno
     * @param passo    distância entre um horário oferecido e o seguinte
     * @param ocupados agendamentos e bloqueios do profissional
     * @param agora    só são oferecidos horários depois deste instante
     */
    public static List<Instant> horariosLivres(List<Intervalo> turnos, Duration duracao, Duration passo,
                                               Collection<Intervalo> ocupados, Instant agora) {
        var livres = new ArrayList<Instant>();
        for (var turno : turnos) {
            for (var inicio = turno.inicio(); !inicio.plus(duracao).isAfter(turno.fim()); inicio = inicio.plus(passo)) {
                var candidato = Intervalo.de(inicio, duracao);
                if (inicio.isAfter(agora) && ocupados.stream().noneMatch(candidato::sobrepoe)) {
                    livres.add(inicio);
                }
            }
        }
        return livres;
    }

    /**
     * Períodos vagos inteiros, para o dono ver onde cabe um encaixe.
     *
     * @param minimo sobras menores que isto não servem para nenhum serviço
     */
    public static List<Intervalo> periodosLivres(List<Intervalo> turnos, Duration minimo,
                                                 Collection<Intervalo> ocupados, Instant agora) {
        var emOrdem = ocupados.stream().sorted(Comparator.comparing(Intervalo::inicio)).toList();
        var livres = new ArrayList<Intervalo>();
        for (var turno : turnos) {
            var livreDesde = turno.inicio().isBefore(agora) ? agora : turno.inicio();
            for (var ocupado : emOrdem) {
                if (ocupado.inicio().isBefore(turno.fim())) {
                    adicionarSeCouber(livres, livreDesde, ocupado.inicio(), minimo);
                    livreDesde = ocupado.fim().isAfter(livreDesde) ? ocupado.fim() : livreDesde;
                }
            }
            adicionarSeCouber(livres, livreDesde, turno.fim(), minimo);
        }
        return livres;
    }

    private static void adicionarSeCouber(List<Intervalo> livres, Instant de, Instant ate, Duration minimo) {
        if (!de.plus(minimo).isAfter(ate)) {
            livres.add(new Intervalo(de, ate));
        }
    }
}
