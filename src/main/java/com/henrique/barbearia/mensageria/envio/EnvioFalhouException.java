package com.henrique.barbearia.mensageria.envio;

import lombok.Getter;

@Getter
public class EnvioFalhouException extends RuntimeException {

    /** Verdadeiro se tentar de novo mais tarde pode funcionar (rede, limite de envio, erro 5xx). */
    private final boolean temporaria;

    public EnvioFalhouException(String mensagem, boolean temporaria, Throwable causa) {
        super(mensagem, causa);
        this.temporaria = temporaria;
    }
}
