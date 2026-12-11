package com.henrique.barbearia.agenda;

import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface ServicoRecusadoRepository extends JpaRepository<ServicoRecusado, Long> {

    List<ServicoRecusado> findByProfissionalId(long profissionalId);

    @Query("select r.profissionalId from ServicoRecusado r where r.servicoId = :servicoId")
    Set<Long> profissionaisQueNaoFazem(long servicoId);
}
