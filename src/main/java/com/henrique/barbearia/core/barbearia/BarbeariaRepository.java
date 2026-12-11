package com.henrique.barbearia.core.barbearia;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BarbeariaRepository extends JpaRepository<Barbearia, Long> {

    Optional<Barbearia> findByWhatsappPhoneNumberIdAndAtivoTrue(String phoneNumberId);

    List<Barbearia> findByAtivoTrueOrderById();
}
