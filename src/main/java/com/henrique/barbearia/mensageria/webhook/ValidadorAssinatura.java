package com.henrique.barbearia.mensageria.webhook;

import com.henrique.barbearia.mensageria.envio.WhatsAppProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Prova que a requisição veio da Meta: HMAC-SHA256 do corpo com o segredo do app. */
@Component
@RequiredArgsConstructor
class ValidadorAssinatura {

    private static final String PREFIXO = "sha256=";

    private final WhatsAppProperties propriedades;

    boolean valida(byte[] corpo, String cabecalho) {
        if (cabecalho == null || !cabecalho.startsWith(PREFIXO)) {
            return false;
        }
        byte[] recebida;
        try {
            recebida = HexFormat.of().parseHex(cabecalho.substring(PREFIXO.length()));
        } catch (IllegalArgumentException e) {
            return false;
        }
        return MessageDigest.isEqual(calcular(corpo), recebida); // tempo constante
    }

    private byte[] calcular(byte[] corpo) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(propriedades.appSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(corpo);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
