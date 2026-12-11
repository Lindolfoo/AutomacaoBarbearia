package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.core.barbearia.Barbearia;
import com.henrique.barbearia.core.cliente.Cliente;
import java.time.ZoneId;

/** Quem está conversando com quem. */
public record Atendimento(Barbearia barbearia, Cliente cliente) {

    public ZoneId fuso() {
        return barbearia.fuso();
    }
}
