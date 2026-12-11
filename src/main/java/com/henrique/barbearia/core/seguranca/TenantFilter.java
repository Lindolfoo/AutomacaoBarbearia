package com.henrique.barbearia.core.seguranca;

import com.henrique.barbearia.core.tenant.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/** Define a barbearia da requisição a partir do token do usuário logado, e só dele. */
class TenantFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest requisicao, HttpServletResponse resposta, FilterChain cadeia)
            throws ServletException, IOException {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken autenticacao)) {
            cadeia.doFilter(requisicao, resposta);
            return;
        }
        long barbeariaId = UsuarioLogado.de(autenticacao.getToken()).barbeariaId();
        // Exceções verificadas atravessam o executarComo embrulhadas e são desembrulhadas aqui.
        try {
            TenantContext.executarComo(barbeariaId, () -> {
                try {
                    cadeia.doFilter(requisicao, resposta);
                } catch (IOException | ServletException e) {
                    throw new FalhaNaCadeia(e);
                }
            });
        } catch (FalhaNaCadeia falha) {
            switch (falha.getCause()) {
                case IOException e -> throw e;
                case ServletException e -> throw e;
                default -> throw falha;
            }
        }
    }

    private static final class FalhaNaCadeia extends RuntimeException {
        FalhaNaCadeia(Exception causa) {
            super(causa);
        }
    }
}
