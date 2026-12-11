package com.henrique.barbearia.agenda;

import com.henrique.barbearia.core.tenant.EntidadeDoTenant;
import jakarta.persistence.Entity;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Serviço que um profissional não faz. O padrão é todos fazerem tudo, então só a exceção é guardada. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ServicoRecusado extends EntidadeDoTenant {

    private long profissionalId;
    private long servicoId;

    ServicoRecusado(long profissionalId, long servicoId) {
        this.profissionalId = profissionalId;
        this.servicoId = servicoId;
    }
}
