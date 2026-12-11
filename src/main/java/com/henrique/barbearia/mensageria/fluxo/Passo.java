package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.mensageria.conversa.ContextoConversa;
import com.henrique.barbearia.mensageria.conversa.EstadoConversa;
import com.henrique.barbearia.mensageria.envio.MensagemSaida;
import java.util.List;

/**
 * Resultado de uma etapa.
 *
 * @param apresentar se verdadeiro, a máquina ainda mostra a pergunta da etapa {@code estado}
 */
public record Passo(EstadoConversa estado, ContextoConversa contexto, List<MensagemSaida> mensagens, boolean apresentar) {

    /** Responde e espera o cliente em {@code estado}. */
    static Passo responder(EstadoConversa estado, ContextoConversa contexto, MensagemSaida... mensagens) {
        return new Passo(estado, contexto, List.of(mensagens), false);
    }

    /** Vai para {@code estado} e faz a pergunta dessa etapa, depois das mensagens informadas. */
    static Passo irPara(EstadoConversa estado, ContextoConversa contexto, MensagemSaida... antes) {
        return new Passo(estado, contexto, List.of(antes), true);
    }

    static Passo menu(String texto) {
        return responder(EstadoConversa.INICIO, ContextoConversa.VAZIO, Acoes.menu(texto));
    }
}
