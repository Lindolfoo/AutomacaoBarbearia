package com.henrique.barbearia.agenda;

import com.henrique.barbearia.core.usuario.UsuarioService;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** O que os clientes fizeram na agenda pelo WhatsApp, para o sino do painel. */
@Service
@RequiredArgsConstructor
@Transactional
public class AvisosService {

    /** @param horario início do atendimento naquele momento; pode ter mudado depois */
    public record Aviso(long agendamentoId, EventoAgenda.Tipo tipo, Instant ocorridoEm, Instant horario,
                        String cliente, String servico, String profissional) {
    }

    private static final Set<EventoAgenda.Tipo> DO_CLIENTE = Set.of(EventoAgenda.Tipo.MARCADO_PELO_CLIENTE,
            EventoAgenda.Tipo.REMARCADO, EventoAgenda.Tipo.CANCELADO_PELO_CLIENTE);
    private static final int MAXIMO = 50;

    private final EventoAgendaRepository eventos;
    private final UsuarioService usuarios;
    private final Clock clock;

    /** @param profissionalId nulo = de todos os profissionais */
    @Transactional(readOnly = true)
    public long naoVistos(long usuarioId, Long profissionalId) {
        return eventos.naoVistos(DO_CLIENTE, profissionalId, usuarioId);
    }

    @Transactional(readOnly = true)
    public List<Aviso> recentes(Long profissionalId) {
        return eventos.recentes(DO_CLIENTE, profissionalId, Limit.of(MAXIMO));
    }

    /** @return até quando a pessoa já tinha visto; o que é mais novo ainda merece destaque */
    public Instant marcarComoVistos(long usuarioId) {
        return usuarios.marcarAvisosVistos(usuarioId, clock.instant());
    }
}
