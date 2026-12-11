package com.henrique.barbearia.agenda;

/** Horário marcado ou remarcado. Quem escuta só deve agir depois do commit. */
public record AgendamentoCriado(long barbeariaId, long agendamentoId, boolean remarcado) {
}
