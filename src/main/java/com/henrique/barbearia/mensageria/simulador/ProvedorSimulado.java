package com.henrique.barbearia.mensageria.simulador;

import com.henrique.barbearia.mensageria.envio.MensagemSaida;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Botoes;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Lista;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Opcao;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Template;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Texto;
import com.henrique.barbearia.mensageria.envio.ProvedorMensagens;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** No lugar da Meta durante o desenvolvimento: guarda as mensagens em memória para a tela do simulador. */
@Component
@Profile("dev")
@ConditionalOnProperty(name = "app.whatsapp.provedor", havingValue = "simulado")
class ProvedorSimulado implements ProvedorMensagens {

    record Balao(boolean doCliente, String texto, List<Opcao> opcoes) {
    }

    private final Map<String, List<Balao>> conversas = new ConcurrentHashMap<>();

    @Override
    public String enviar(Destino destino, MensagemSaida mensagem) {
        registrar(destino.telefone() != null ? destino.telefone() : destino.whatsappUserId(), switch (mensagem) {
            case Texto t -> new Balao(false, t.corpo(), List.of());
            case Botoes b -> new Balao(false, b.corpo(), b.opcoes());
            case Lista l -> new Balao(false, l.corpo(), l.opcoes());
            case Template t -> new Balao(false, t.previa(), t.botoes());
        });
        return "simulado." + UUID.randomUUID();
    }

    void registrar(String telefone, Balao balao) {
        conversas.computeIfAbsent(telefone, t -> new CopyOnWriteArrayList<>()).add(balao);
    }

    List<Balao> conversa(String telefone) {
        return conversas.getOrDefault(telefone, List.of());
    }
}
