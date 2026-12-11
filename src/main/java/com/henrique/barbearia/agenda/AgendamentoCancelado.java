package com.henrique.barbearia.agenda;

/** O horário já voltou a ficar livre. Quem escuta só deve agir depois do commit. */
public record AgendamentoCancelado(long barbeariaId, long agendamentoId, boolean peloCliente) {
}
