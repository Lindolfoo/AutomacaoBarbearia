package com.henrique.barbearia.agenda;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface BloqueioAgendaRepository extends JpaRepository<BloqueioAgenda, Long> {

    @Query("""
            select b from BloqueioAgenda b join fetch b.profissional
            where b.inicio < :ate and b.fim > :de order by b.inicio
            """)
    List<BloqueioAgenda> noPeriodo(Instant de, Instant ate);
}
