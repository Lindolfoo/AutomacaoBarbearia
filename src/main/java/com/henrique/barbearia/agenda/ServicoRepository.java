package com.henrique.barbearia.agenda;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ServicoRepository extends JpaRepository<Servico, Long> {

    List<Servico> findByAtivoTrueOrderById();

    List<Servico> findAllByOrderByAtivoDescIdAsc();
}
