package com.henrique.barbearia.shared;

import java.util.Optional;

/** Telefones no formato da Meta: só dígitos, com DDI (5511919904130). */
public final class Telefones {

    private Telefones() {
    }

    /** Aceita "(11) 91990-4130". Vazio vira nulo. */
    public static String normalizar(String telefone) {
        String digitos = telefone == null ? "" : telefone.replaceAll("\\D", "").replaceFirst("^0+", "");
        if (digitos.isEmpty()) {
            return null;
        }
        if (digitos.length() == 10 || digitos.length() == 11) {
            digitos = "55" + digitos;
        }
        if (digitos.length() < 12 || digitos.length() > 15) {
            throw new RegraDeNegocioException("Confira o telefone: informe o DDD e o número.");
        }
        return digitos;
    }

    /** A Meta identifica parte dos celulares brasileiros sem o nono dígito. Devolve a outra forma do mesmo número. */
    public static Optional<String> comOuSemNonoDigito(String telefone) {
        if (telefone.matches("55\\d{2}9[6-9]\\d{7}")) {
            return Optional.of(telefone.substring(0, 4) + telefone.substring(5));
        }
        if (telefone.matches("55\\d{2}[6-9]\\d{7}")) {
            return Optional.of(telefone.substring(0, 4) + "9" + telefone.substring(4));
        }
        return Optional.empty();
    }
}
