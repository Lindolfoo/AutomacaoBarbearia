package com.henrique.barbearia.agenda;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface HorarioProfissionalRepository extends JpaRepository<HorarioProfissional, Long> {

    List<HorarioProfissional> findByProfissionalId(long profissionalId);
}
