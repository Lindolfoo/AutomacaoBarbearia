package com.henrique.barbearia.agenda;

/**
 * Horário marcado ou remarcado. Quem escuta só deve agir depois do commit.
 *
 * @param peloCliente falso = a barbearia marcou ou mudou pelo painel
 */
public record AgendamentoCriado(long barbeariaId, long agendamentoId, boolean remarcado, boolean peloCliente) {
}
