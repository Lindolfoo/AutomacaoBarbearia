package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.mensageria.conversa.ContextoConversa;
import com.henrique.barbearia.mensageria.conversa.EstadoConversa;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Primeiro contato ou fim de um agendamento: qualquer mensagem mostra o menu. */
@Component
class InicioHandler implements EtapaHandler {

    @Override
    public Set<EstadoConversa> estados() {
        return Set.of(EstadoConversa.INICIO, EstadoConversa.AGENDADO);
    }

    @Override
    public Passo apresentar(Atendimento a, ContextoConversa contexto) {
        return Passo.menu("Oi, " + a.cliente().getNome() + "! Aqui é a *" + a.barbearia().getNome()
                + "*. O que você quer fazer?");
    }

    @Override
    public Passo tratar(Atendimento a, ContextoConversa contexto, MensagemRecebida mensagem) {
        return apresentar(a, contexto);
    }
}
