package com.henrique.barbearia.core.seguranca;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

/** Limita os POSTs por IP em janelas de um minuto. Em memória, porque há um só servidor. */
class LimiteDeRequisicoesFilter extends OncePerRequestFilter {

    private final int limitePorMinuto;
    private final Cache<String, AtomicInteger> contadores = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(1))
            .maximumSize(50_000)
            .build();

    LimiteDeRequisicoesFilter(int limitePorMinuto) {
        this.limitePorMinuto = limitePorMinuto;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest requisicao) {
        return !"POST".equals(requisicao.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest requisicao, HttpServletResponse resposta, FilterChain cadeia)
            throws ServletException, IOException {
        int usadas = contadores.get(requisicao.getRemoteAddr(), ip -> new AtomicInteger()).incrementAndGet();
        if (usadas > limitePorMinuto) {
            resposta.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            resposta.setHeader("Retry-After", "60");
            resposta.setContentType("text/plain;charset=UTF-8");
            resposta.getWriter().write("Muitas tentativas. Aguarde um minuto e tente de novo.");
            return;
        }
        cadeia.doFilter(requisicao, resposta);
    }
}
