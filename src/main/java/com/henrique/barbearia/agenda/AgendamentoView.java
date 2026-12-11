package com.henrique.barbearia.agenda;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Agendamento pronto para exibir, sem depender da sessão do Hibernate.
 *
 * @param lembraremos o cliente ainda vai receber o lembrete da véspera
 */
public record AgendamentoView(long id, long clienteId, String cliente, String telefone, long profissionalId,
                              String profissional, long servicoId, String servico, BigDecimal preco,
                              Instant inicio, Instant fim, StatusAgendamento status, boolean confirmado, boolean lembraremos) {

    static AgendamentoView de(Agendamento a) {
        return new AgendamentoView(a.getId(), a.getCliente().getId(), a.getCliente().getNome(),
                a.getCliente().getTelefone(), a.getProfissional().getId(), a.getProfissional().getNome(),
                a.getServico().getId(), a.getServico().getNome(), a.getPreco(), a.getInicio(), a.getFim(),
                a.getStatus(), a.isConfirmado(), a.getLembrarEm() != null && !a.isLembreteEnviado());
    }

    public boolean pendente() {
        return StatusAgendamento.PENDENTES.contains(status);
    }
}
