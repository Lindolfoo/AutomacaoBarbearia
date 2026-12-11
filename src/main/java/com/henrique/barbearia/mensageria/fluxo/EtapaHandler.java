package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.mensageria.conversa.ContextoConversa;
import com.henrique.barbearia.mensageria.conversa.EstadoConversa;
import java.util.Set;

/** Uma etapa da conversa (padrão State). */
interface EtapaHandler {

    Set<EstadoConversa> estados();

    /**
     * O cliente pode tocar numa lista anterior para trocar uma escolha. Verdadeiro se o toque é desta etapa e o
     * contexto já tem o que ela precisa, mesmo com a conversa adiante.
     */
    default boolean reconhece(MensagemRecebida mensagem, ContextoConversa contexto) {
        return false;
    }

    /** Faz a pergunta da etapa. */
    Passo apresentar(Atendimento atendimento, ContextoConversa contexto);

    /** Interpreta a resposta do cliente. */
    Passo tratar(Atendimento atendimento, ContextoConversa contexto, MensagemRecebida mensagem);
}
