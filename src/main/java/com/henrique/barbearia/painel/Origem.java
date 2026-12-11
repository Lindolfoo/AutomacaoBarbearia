package com.henrique.barbearia.painel;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;

/** Página em que a pessoa estava ao tocar num botão, para voltar a ela depois da ação. */
final class Origem {

    private Origem() {
    }

    /** Só caminhos do painel ou a tela de login: o cabeçalho Referer vem do navegador e não é confiável. */
    static String de(HttpServletRequest requisicao) {
        try {
            var origem = URI.create(requisicao.getHeader("Referer"));
            String caminho = origem.getPath();
            boolean conhecida = caminho.equals("/painel") || caminho.startsWith("/painel/") || caminho.equals("/login");
            if (!conhecida || caminho.contains("//")) {
                return "/painel";
            }
            return origem.getRawQuery() == null ? caminho : caminho + "?" + origem.getRawQuery();
        } catch (RuntimeException e) {
            return "/painel";
        }
    }

    static String redirecionar(HttpServletRequest requisicao) {
        return "redirect:" + de(requisicao);
    }
}
