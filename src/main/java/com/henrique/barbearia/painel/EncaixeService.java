package com.henrique.barbearia.painel;

import com.henrique.barbearia.agenda.AgendaService;
import com.henrique.barbearia.agenda.AgendamentoView;
import com.henrique.barbearia.core.cliente.ClienteService;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cliente novo e horário entram juntos: se o horário não couber, o cadastro também é desfeito. */
@Service
@RequiredArgsConstructor
class EncaixeService {

    private final ClienteService clientes;
    private final AgendaService agenda;

    /** @param clienteId nulo = cadastra (ou encontra pelo telefone) usando nome e telefone */
    @Transactional
    public AgendamentoView encaixar(Long clienteId, String nome, String telefone, long servicoId, long profissionalId,
                                    Instant inicio) {
        long cliente = clienteId == null ? clientes.cadastrar(nome, telefone).getId() : clienteId;
        return agenda.encaixar(cliente, servicoId, profissionalId, inicio);
    }
}
