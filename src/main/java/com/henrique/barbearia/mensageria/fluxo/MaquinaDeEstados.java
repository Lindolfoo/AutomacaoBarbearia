package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.mensageria.conversa.Conversa;
import com.henrique.barbearia.mensageria.conversa.EstadoConversa;
import com.henrique.barbearia.mensageria.envio.MensagemSaida;
import com.henrique.barbearia.shared.NaoEncontradoException;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Leva a conversa de uma etapa à outra e junta as mensagens que serão enviadas. */
@Component
class MaquinaDeEstados {

    /** Uma mensagem nunca atravessa mais etapas que isso; protege contra um ciclo entre handlers. */
    private static final int MAXIMO_DE_PASSOS = 10;

    private final Map<EstadoConversa, EtapaHandler> etapas = new EnumMap<>(EstadoConversa.class);
    private final AcoesGlobais globais;

    MaquinaDeEstados(List<EtapaHandler> handlers, AcoesGlobais globais) {
        handlers.forEach(h -> h.estados().forEach(e -> etapas.put(e, h)));
        this.globais = globais;
        for (var estado : EstadoConversa.values()) {
            if (!etapas.containsKey(estado)) {
                throw new IllegalStateException("Nenhum handler para " + estado);
            }
        }
    }

    List<MensagemSaida> avancar(Atendimento atendimento, Conversa conversa, MensagemRecebida mensagem) {
        if (conversa.isPausadaParaHumano()) {
            if (globais.devolveAoRobo(mensagem)) {
                conversa.retomar();
            } else if (!globais.permitidaEmPausa(mensagem)) {
                return List.of();
            }
        }
        var saida = new ArrayList<MensagemSaida>();
        Passo passo;
        try {
            passo = percorrer(atendimento, conversa, mensagem, saida);
        } catch (RegraDeNegocioException | NaoEncontradoException e) {
            passo = Passo.menu(e.getMessage() + " Posso ajudar com mais alguma coisa?");
            saida.clear();
            saida.addAll(passo.mensagens());
        }
        conversa.avancar(passo.estado(), passo.contexto());
        return saida;
    }

    private EtapaHandler etapaDa(MensagemRecebida mensagem, Conversa conversa) {
        return etapas.values().stream().filter(e -> e.reconhece(mensagem, conversa.getContexto())).findFirst()
                .orElseGet(() -> etapas.get(conversa.getEstadoAtual()));
    }

    private Passo percorrer(Atendimento a, Conversa conversa, MensagemRecebida mensagem, List<MensagemSaida> saida) {
        var passo = globais.tratar(a, conversa, mensagem)
                .orElseGet(() -> etapaDa(mensagem, conversa).tratar(a, conversa.getContexto(), mensagem));
        saida.addAll(passo.mensagens());
        for (int i = 0; passo.apresentar(); i++) {
            if (i == MAXIMO_DE_PASSOS) {
                throw new IllegalStateException("A conversa não saiu do lugar em " + passo.estado());
            }
            passo = etapas.get(passo.estado()).apresentar(a, passo.contexto());
            saida.addAll(passo.mensagens());
        }
        return passo;
    }
}
