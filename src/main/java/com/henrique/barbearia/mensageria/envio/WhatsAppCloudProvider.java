package com.henrique.barbearia.mensageria.envio;

import com.henrique.barbearia.mensageria.envio.MensagemSaida.Botoes;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Lista;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Opcao;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Template;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Texto;
import java.net.ConnectException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/** Envia pela Graph API da Meta. */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.whatsapp.provedor", havingValue = "cloud", matchIfMissing = true)
public class WhatsAppCloudProvider implements ProvedorMensagens {

    private final RestClient cliente;
    private final WhatsAppProperties propriedades;

    public WhatsAppCloudProvider(RestClient.Builder builder, WhatsAppProperties propriedades) {
        var http = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        http.setReadTimeout(Duration.ofSeconds(10));
        this.propriedades = propriedades;
        this.cliente = builder
                .requestFactory(http)
                .baseUrl(propriedades.urlBase() + "/" + propriedades.versaoApi())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + propriedades.token())
                .build();
    }

    @Override
    public String enviar(Destino destino, MensagemSaida mensagem) {
        var corpo = corpo(destino, mensagem);
        for (int tentativa = 1; ; tentativa++) {
            try {
                return postar(destino.remetente(), corpo);
            } catch (RestClientException e) {
                if (tentativa >= propriedades.tentativas() || !podeRepetir(e)) {
                    throw new EnvioFalhouException(descrever(e), temporaria(e), e);
                }
                log.warn("Envio falhou (tentativa {}): {}", tentativa, descrever(e));
                esperar(propriedades.esperaEntreTentativas().multipliedBy(tentativa));
            }
        }
    }

    private String postar(String remetente, Map<String, Object> corpo) {
        var resposta = cliente.post().uri("/{remetente}/messages", remetente)
                .contentType(MediaType.APPLICATION_JSON)
                .body(corpo)
                .retrieve()
                .body(JsonNode.class);
        String id = resposta == null ? "" : resposta.at("/messages/0/id").asString("");
        if (id.isEmpty()) {
            throw new EnvioFalhouException("Resposta da Meta sem id de mensagem", false, null);
        }
        return id;
    }

    /**
     * Só repete quando é seguro que a mensagem não saiu. Se a resposta demorou demais (read timeout), a Meta
     * pode já ter enviado, e repetir mandaria a mesma mensagem duas vezes.
     */
    private static boolean podeRepetir(RestClientException e) {
        return e instanceof RestClientResponseException r ? statusTemporario(r.getStatusCode()) : naoConectou(e);
    }

    private static boolean temporaria(RestClientException e) {
        return podeRepetir(e);
    }

    private static boolean statusTemporario(HttpStatusCode status) {
        return status.is5xxServerError() || status.value() == 429;
    }

    private static boolean naoConectou(RestClientException e) {
        return e instanceof ResourceAccessException
                && (e.getCause() instanceof ConnectException || e.getCause() instanceof HttpConnectTimeoutException);
    }

    /** Código e mensagem de erro da Meta, sem o corpo enviado, que tem dados do cliente. */
    private static String descrever(RestClientException e) {
        if (e instanceof RestClientResponseException r) {
            String codigo = "";
            try {
                var erro = r.getResponseBodyAs(JsonNode.class);
                codigo = erro == null ? "" : " código " + erro.at("/error/code").asString("?")
                        + ": " + erro.at("/error/message").asString("");
            } catch (RuntimeException ignorada) {
                // Corpo que não é JSON: o status basta.
            }
            return "HTTP " + r.getStatusCode().value() + codigo;
        }
        return e.getCause() == null ? e.getClass().getSimpleName() : e.getCause().getClass().getSimpleName();
    }

    private static void esperar(Duration tempo) {
        try {
            Thread.sleep(tempo);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EnvioFalhouException("Envio interrompido", true, e);
        }
    }

    private Map<String, Object> corpo(Destino destino, MensagemSaida mensagem) {
        var corpo = new LinkedHashMap<String, Object>();
        corpo.put("messaging_product", "whatsapp");
        corpo.put("recipient_type", "individual");
        if (destino.telefone() != null) {
            corpo.put("to", destino.telefone());
        } else {
            corpo.put("recipient", destino.whatsappUserId());
        }
        switch (mensagem) {
            case Texto t -> {
                corpo.put("type", "text");
                corpo.put("text", Map.of("body", t.corpo()));
            }
            case Botoes b -> interativa(corpo, "button", b.corpo(), Map.of("buttons", b.opcoes().stream()
                    .map(o -> Map.of("type", "reply", "reply", Map.of("id", o.id(), "title", o.titulo())))
                    .toList()));
            case Lista l -> interativa(corpo, "list", l.corpo(), Map.of(
                    "button", l.botao(),
                    "sections", List.of(Map.of("rows", l.opcoes().stream().map(WhatsAppCloudProvider::linha).toList()))));
            case Template t -> {
                corpo.put("type", "template");
                corpo.put("template", template(t));
            }
        }
        return corpo;
    }

    private static void interativa(Map<String, Object> corpo, String tipo, String texto, Map<String, Object> acao) {
        corpo.put("type", "interactive");
        corpo.put("interactive", Map.of("type", tipo, "body", Map.of("text", texto), "action", acao));
    }

    private static Map<String, String> linha(Opcao o) {
        return o.descricao() == null
                ? Map.of("id", o.id(), "title", o.titulo())
                : Map.of("id", o.id(), "title", o.titulo(), "description", o.descricao());
    }

    private Map<String, Object> template(Template t) {
        var componentes = new ArrayList<Map<String, Object>>();
        if (!t.parametros().isEmpty()) {
            componentes.add(Map.of("type", "body", "parameters",
                    t.parametros().stream().map(p -> Map.of("type", "text", "text", p)).toList()));
        }
        IntStream.range(0, t.botoes().size()).forEach(i -> componentes.add(Map.of(
                "type", "button", "sub_type", "quick_reply", "index", String.valueOf(i),
                "parameters", List.of(Map.of("type", "payload", "payload", t.botoes().get(i).id())))));
        return Map.of("name", t.nome(), "language", Map.of("code", propriedades.idiomaTemplates()),
                "components", componentes);
    }
}
