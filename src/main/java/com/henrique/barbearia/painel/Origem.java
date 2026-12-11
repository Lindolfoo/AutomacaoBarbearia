package com.henrique.barbearia.painel;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.Set;

/** Página em que a pessoa estava ao tocar num botão, para voltar a ela depois da ação. */
final class Origem {

    private static final Set<String> PUBLICAS = Set.of("/login", "/privacidade", "/esqueci-senha", "/nova-senha");

    private Origem() {
    }

    /** Só caminhos do painel ou as páginas públicas: o cabeçalho Referer vem do navegador e não é confiável. */
    static String de(HttpServletRequest requisicao) {
        try {
            var origem = URI.create(requisicao.getHeader("Referer"));
            String caminho = origem.getPath();
            boolean conhecida = caminho.equals("/painel") || caminho.startsWith("/painel/") || PUBLICAS.contains(caminho);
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
