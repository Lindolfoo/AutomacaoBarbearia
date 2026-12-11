package com.henrique.barbearia.core.email;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param somenteNoLog escreve a mensagem no log em vez de enviar; só para desenvolvimento */
@ConfigurationProperties("app.email")
public record EmailProperties(String remetente, boolean somenteNoLog) {
}
