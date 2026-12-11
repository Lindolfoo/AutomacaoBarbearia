package com.henrique.barbearia.agenda;

import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ProfissionalRepository extends JpaRepository<Profissional, Long> {

    List<Profissional> findByAtivoTrueOrderById();

    List<Profissional> findAllByOrderByAtivoDescIdAsc();

    /**
     * Trava a agenda dos profissionais até o fim da transação. Sempre em ordem de id, para duas
     * transações nunca esperarem uma pela outra.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Profissional p where p.ativo = true and (:id is null or p.id = :id) order by p.id")
    List<Profissional> travarAtivos(Long id);
}
