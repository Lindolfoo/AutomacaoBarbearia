package com.henrique.barbearia.mensageria.envio;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Sem os segredos a aplicação não sobe: melhor do que aceitar webhook sem assinatura. */
@Validated
@ConfigurationProperties("app.whatsapp")
public record WhatsAppProperties(
        @NotBlank String urlBase,
        @NotBlank String versaoApi,
        @NotBlank String token,
        @NotBlank String appSecret,
        @NotBlank String tokenVerificacao,
        @NotBlank String idiomaTemplates,
        @Min(1) int tentativas,
        @NotNull Duration esperaEntreTentativas) {
}
