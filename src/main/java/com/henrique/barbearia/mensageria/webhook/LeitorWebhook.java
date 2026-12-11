package com.henrique.barbearia.mensageria.webhook;

import com.henrique.barbearia.mensageria.conversa.Mensagem;
import com.henrique.barbearia.mensageria.fluxo.MensagemRecebida;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Traduz o JSON da Meta. Um único webhook pode trazer várias mensagens, de várias barbearias. */
@Component
@RequiredArgsConstructor
class LeitorWebhook {

    record StatusRecebido(String phoneNumberId, String whatsappMessageId, Mensagem.Status status) {
    }

    record Conteudo(List<MensagemRecebida> mensagens, List<StatusRecebido> status) {
    }

    /** Não pedem resposta: um "joinha" na confirmação não pode abrir o menu. */
    private static final Set<String> IGNORADAS = Set.of("reaction", "system", "unsupported");

    private final JsonMapper json;

    Conteudo ler(byte[] corpo) {
        var conteudo = new Conteudo(new ArrayList<>(), new ArrayList<>());
        for (var entrada : json.readTree(corpo).path("entry")) {
            for (var mudanca : entrada.path("changes")) {
                if ("messages".equals(mudanca.path("field").asString(""))) {
                    lerMudanca(mudanca.path("value"), conteudo);
                }
            }
        }
        return conteudo;
    }

    private static void lerMudanca(JsonNode valor, Conteudo conteudo) {
        String phoneNumberId = valor.at("/metadata/phone_number_id").asString("");
        for (var m : valor.path("messages")) {
            String telefone = textoOuNulo(m.path("from"));
            String userId = textoOuNulo(m.path("from_user_id"));
            String id = textoOuNulo(m.path("id"));
            if (id != null && !IGNORADAS.contains(m.path("type").asString("")) && (telefone != null || userId != null)) {
                conteudo.mensagens().add(new MensagemRecebida(phoneNumberId, id, telefone, userId,
                        nome(valor, telefone, userId), texto(m), acao(m)));
            }
        }
        for (var s : valor.path("statuses")) {
            var status = switch (s.path("status").asString("")) {
                case "delivered" -> Mensagem.Status.ENTREGUE;
                case "read" -> Mensagem.Status.LIDA;
                case "failed" -> Mensagem.Status.FALHOU;
                default -> null;
            };
            if (status != null) {
                conteudo.status().add(new StatusRecebido(phoneNumberId, s.path("id").asString(""), status));
            }
        }
    }

    private static String nome(JsonNode valor, String telefone, String userId) {
        for (var contato : valor.path("contacts")) {
            boolean mesmoCliente = userId != null && userId.equals(contato.path("user_id").asString(""))
                    || telefone != null && telefone.equals(contato.path("wa_id").asString(""));
            if (mesmoCliente) {
                return textoOuNulo(contato.at("/profile/name"));
            }
        }
        return null;
    }

    private static String texto(JsonNode m) {
        return switch (m.path("type").asString("")) {
            case "text" -> m.at("/text/body").asString("");
            case "button" -> m.at("/button/text").asString("");
            case "interactive" -> resposta(m).path("title").asString("");
            default -> "[" + m.path("type").asString("mensagem") + "]"; // áudio, imagem, figurinha...
        };
    }

    private static String acao(JsonNode m) {
        return switch (m.path("type").asString("")) {
            case "button" -> textoOuNulo(m.at("/button/payload"));
            case "interactive" -> textoOuNulo(resposta(m).path("id"));
            default -> null;
        };
    }

    private static JsonNode resposta(JsonNode m) {
        var interativa = m.path("interactive");
        return interativa.has("list_reply") ? interativa.path("list_reply") : interativa.path("button_reply");
    }

    private static String textoOuNulo(JsonNode no) {
        String valor = no.asString("");
        return valor.isBlank() ? null : valor;
    }
}
