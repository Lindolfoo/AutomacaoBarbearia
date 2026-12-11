package com.henrique.barbearia.core.seguranca;

import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.core.usuario.UsuarioRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;

/**
 * Autentica o painel pelo JWT guardado em cookie HttpOnly.
 *
 * <p>Não usa o resource server do Spring porque ele desliga o CSRF quando encontra o token, e com cookie o
 * CSRF é necessário. O token é curto, mas se renova durante o uso, conferindo no banco se o usuário ainda existe.
 */
@RequiredArgsConstructor
class CookieJwtFilter extends OncePerRequestFilter {

    private final JwtDecoder decodificador;
    private final TokenService tokens;
    private final UsuarioRepository usuarios;
    private final SegurancaProperties propriedades;
    private final Clock clock;

    @Override
    protected void doFilterInternal(HttpServletRequest requisicao, HttpServletResponse resposta, FilterChain cadeia)
            throws ServletException, IOException {
        var cookie = WebUtils.getCookie(requisicao, TokenService.COOKIE);
        if (cookie != null && !cookie.getValue().isEmpty()) {
            autenticar(cookie.getValue(), resposta);
        }
        cadeia.doFilter(requisicao, resposta);
    }

    private void autenticar(String valor, HttpServletResponse resposta) {
        Jwt token;
        try {
            token = decodificador.decode(valor);
        } catch (JwtException e) {
            return;
        }
        if (passouDaMetade(token) && !renovar(token, resposta)) {
            return;
        }
        var papel = new SimpleGrantedAuthority("ROLE_" + UsuarioLogado.de(token).papel());
        var contexto = SecurityContextHolder.createEmptyContext();
        contexto.setAuthentication(new JwtAuthenticationToken(token, List.of(papel)));
        SecurityContextHolder.setContext(contexto);
    }

    private boolean passouDaMetade(Jwt token) {
        return clock.instant().isAfter(token.getIssuedAt().plus(propriedades.jwtValidade().dividedBy(2)));
    }

    private boolean renovar(Jwt token, HttpServletResponse resposta) {
        var logado = UsuarioLogado.de(token);
        var usuario = TenantContext.executarComo(logado.barbeariaId(),
                () -> usuarios.buscarAtivo(logado.id(), logado.barbeariaId()));
        usuario.ifPresent(u -> resposta.addHeader(HttpHeaders.SET_COOKIE, tokens.cookie(u).toString()));
        return usuario.isPresent();
    }
}
