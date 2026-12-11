package com.henrique.barbearia.mensageria.conversa;

import java.time.LocalDate;

/**
 * O que o cliente já escolheu. Guardado em {@code contexto_json}.
 *
 * @param profissionalId nulo = qualquer um
 * @param remarcandoId   agendamento que será movido, se for uma remarcação
 */
public record ContextoConversa(Long servicoId, Long profissionalId, LocalDate dia, Long remarcandoId) {

    public static final ContextoConversa VAZIO = new ContextoConversa(null, null, null, null);

    public ContextoConversa comServico(long id) {
        return new ContextoConversa(id, null, null, null);
    }

    public ContextoConversa comProfissional(Long id) {
        return new ContextoConversa(servicoId, id, null, remarcandoId);
    }

    public ContextoConversa comDia(LocalDate novoDia) {
        return new ContextoConversa(servicoId, profissionalId, novoDia, remarcandoId);
    }
}
