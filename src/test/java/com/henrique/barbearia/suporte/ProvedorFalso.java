package com.henrique.barbearia.suporte;

import com.henrique.barbearia.mensageria.envio.EnvioFalhouException;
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

/** No lugar da Meta: guarda o que foi enviado e anota o que a API de verdade recusaria. */
public class ProvedorFalso implements ProvedorMensagens {

    public record Enviada(Destino destino, MensagemSaida mensagem, String id) {
    }

    private final List<Enviada> enviadas = new CopyOnWriteArrayList<>();
    private final List<String> violacoes = new CopyOnWriteArrayList<>();
    /** Próxima falha por barbearia (phone_number_id). */
    private final Map<String, EnvioFalhouException> falhas = new ConcurrentHashMap<>();

    @Override
    public String enviar(Destino destino, MensagemSaida mensagem) {
        var falha = falhas.remove(destino.remetente());
        if (falha != null) {
            throw falha;
        }
        conferirLimites(mensagem);
        String id = "wamid." + UUID.randomUUID();
        enviadas.add(new Enviada(destino, mensagem, id));
        return id;
    }

    public void falharNoProximoEnvio(Loja loja, boolean temporaria) {
        falhas.put(loja.numero(), new EnvioFalhouException("falha provocada pelo teste", temporaria, null));
    }

    public List<Enviada> enviadasPela(Loja loja) {
        return enviadas.stream().filter(e -> e.destino().remetente().equals(loja.numero())).toList();
    }

    public List<MensagemSaida> recebidasPor(Loja loja, String contato) {
        return enviadasPela(loja).stream()
                .filter(e -> contato.equals(e.destino().telefone()) || contato.equals(e.destino().whatsappUserId()))
                .map(Enviada::mensagem).toList();
    }

    public List<String> violacoes() {
        return violacoes;
    }

    void limpar() {
        enviadas.clear();
        violacoes.clear();
        falhas.clear();
    }

    public static List<Opcao> opcoes(MensagemSaida mensagem) {
        return switch (mensagem) {
            case Botoes b -> b.opcoes();
            case Lista l -> l.opcoes();
            case Template t -> t.botoes();
            case Texto t -> List.of();
        };
    }

    private void conferirLimites(MensagemSaida mensagem) {
        var opcoes = opcoes(mensagem);
        exigir(opcoes.stream().map(Opcao::id).distinct().count() == opcoes.size(), "ids repetidos", mensagem);
        exigir(opcoes.stream().noneMatch(o -> o.titulo().isBlank()), "título vazio", mensagem);
        switch (mensagem) {
            case Botoes b -> {
                exigir(opcoes.size() <= 3, "mais de 3 botões", b);
                exigir(opcoes.stream().allMatch(o -> o.titulo().length() <= 20), "botão com mais de 20 caracteres", b);
            }
            case Lista l -> {
                exigir(opcoes.size() <= 10, "mais de 10 linhas", l);
                exigir(opcoes.stream().allMatch(o -> o.titulo().length() <= 24), "título com mais de 24 caracteres", l);
                exigir(opcoes.stream().allMatch(o -> o.descricao() == null || o.descricao().length() <= 72),
                        "descrição com mais de 72 caracteres", l);
                exigir(l.botao().length() <= 20, "botão da lista com mais de 20 caracteres", l);
            }
            case Template t -> exigir(t.parametros().stream().noneMatch(p -> p.isBlank() || p.contains("\n")),
                    "parâmetro inválido", t);
            case Texto t -> exigir(!t.corpo().isBlank() && t.corpo().length() <= 4096, "texto inválido", t);
        }
    }

    private void exigir(boolean condicao, String problema, MensagemSaida mensagem) {
        if (!condicao) {
            violacoes.add(problema + ": " + mensagem);
        }
    }
}
