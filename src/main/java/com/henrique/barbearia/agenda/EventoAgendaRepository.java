package com.henrique.barbearia.agenda;

import java.time.Instant;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface EventoAgendaRepository extends JpaRepository<EventoAgenda, Long> {

    @Query("select count(e) from EventoAgenda e where e.tipo in :tipos and e.ocorridoEm >= :de and e.ocorridoEm < :ate")
    long contar(Collection<EventoAgenda.Tipo> tipos, Instant de, Instant ate);
}
