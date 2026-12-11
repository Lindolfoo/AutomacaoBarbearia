package com.henrique.barbearia.mensageria.fluxo;

import java.text.Normalizer;
import java.util.Locale;

final class Textos {

    private Textos() {
    }

    /** Minúsculas, sem acento nem pontuação: "Olá!!" vira "ola". */
    static String normalizar(String texto) {
        return Normalizer.normalize(texto == null ? "" : texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9+:/ ]", " ")
                .replaceAll("\\s+", " ")
                .strip();
    }
}
