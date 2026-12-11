package com.henrique.barbearia.mensageria.webhook;

import com.henrique.barbearia.mensageria.envio.WhatsAppProperties;
import com.henrique.barbearia.mensageria.fluxo.ProcessadorMensagens;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;

@Slf4j
@Tag(name = "Webhook do WhatsApp")
@RestController
@RequestMapping("/webhook/whatsapp")
@RequiredArgsConstructor
class WebhookController {

    private final WhatsAppProperties propriedades;
    private final ValidadorAssinatura assinatura;
    private final LeitorWebhook leitor;
    private final ProcessadorMensagens processador;

    /** Chamado uma vez pela Meta, quando o webhook é cadastrado. */
    @GetMapping(produces = "text/plain")
    ResponseEntity<String> verificar(@RequestParam("hub.mode") String modo,
                                     @RequestParam("hub.verify_token") String token,
                                     @RequestParam("hub.challenge") String desafio) {
        boolean confere = "subscribe".equals(modo) && MessageDigest.isEqual(
                token.getBytes(StandardCharsets.UTF_8),
                propriedades.tokenVerificacao().getBytes(StandardCharsets.UTF_8));
        return confere ? ResponseEntity.ok(desafio) : ResponseEntity.status(HttpStatus.FORBIDDEN).build();
    }

    /** Só confere a assinatura e enfileira, para responder rápido. */
    @PostMapping
    ResponseEntity<Void> receber(@RequestBody byte[] corpo,
                                 @RequestHeader(name = "X-Hub-Signature-256", required = false) String cabecalho) {
        if (!assinatura.valida(corpo, cabecalho)) {
            log.warn("Webhook recusado: assinatura inválida");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        try {
            var conteudo = leitor.ler(corpo);
            conteudo.mensagens().forEach(processador::processarEmSegundoPlano);
            conteudo.status().forEach(s -> processador.atualizarStatusEmSegundoPlano(
                    s.phoneNumberId(), s.whatsappMessageId(), s.status()));
            return ResponseEntity.ok().build();
        } catch (JacksonException e) {
            log.warn("Webhook recusado: JSON inválido");
            return ResponseEntity.badRequest().build();
        } catch (TaskRejectedException e) {
            // A Meta reenvia depois; o que já entrou na fila é reconhecido como duplicado.
            log.error("Fila de mensagens cheia");
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
    }
}
