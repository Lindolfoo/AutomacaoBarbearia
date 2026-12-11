package com.henrique.barbearia.agenda;

import com.henrique.barbearia.agenda.AvisosService.Aviso;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface EventoAgendaRepository extends JpaRepository<EventoAgenda, Long> {

    @Query("select count(e) from EventoAgenda e where e.tipo in :tipos and e.ocorridoEm >= :de and e.ocorridoEm < :ate")
    long contar(Collection<EventoAgenda.Tipo> tipos, Instant de, Instant ate);

    /** @param profissionalId nulo = todos */
    @Query("""
            select new com.henrique.barbearia.agenda.AvisosService$Aviso(
                a.id, e.tipo, e.ocorridoEm, e.horario, a.cliente.nome, a.servico.nome, p.nome)
            from EventoAgenda e join Agendamento a on a.id = e.agendamentoId join Profissional p on p.id = e.profissionalId
            where e.tipo in :tipos and (:profissionalId is null or e.profissionalId = :profissionalId
                                     or e.profissionalAnteriorId = :profissionalId)
            order by e.ocorridoEm desc, e.id desc
            """)
    List<Aviso> recentes(Collection<EventoAgenda.Tipo> tipos, Long profissionalId, Limit limite);

    @Query("""
            select count(e) from EventoAgenda e
            where e.tipo in :tipos and (:profissionalId is null or e.profissionalId = :profissionalId
                                     or e.profissionalAnteriorId = :profissionalId)
              and e.ocorridoEm > (select u.avisosVistosEm from Usuario u where u.id = :usuarioId)
            """)
    long naoVistos(Collection<EventoAgenda.Tipo> tipos, Long profissionalId, long usuarioId);
}
