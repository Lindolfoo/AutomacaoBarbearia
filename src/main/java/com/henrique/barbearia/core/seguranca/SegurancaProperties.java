package com.henrique.barbearia.core.seguranca;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.seguranca")
public record SegurancaProperties(
        @NotNull @Size(min = 32, message = "JWT_SEGREDO deve ter pelo menos 32 caracteres") String jwtSegredo,
        @NotNull Duration jwtValidade,
        boolean cookieSeguro,
        @Min(1) int limiteLoginPorMinuto,
        @Min(1) int limiteWebhookPorMinuto) {
}
