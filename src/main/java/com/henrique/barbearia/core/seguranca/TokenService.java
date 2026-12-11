package com.henrique.barbearia.core.seguranca;

import com.henrique.barbearia.core.usuario.Usuario;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TokenService {

    public static final String COOKIE = "barbearia_token";

    private final JwtEncoder codificador;
    private final SegurancaProperties propriedades;
    private final Clock clock;

    public String gerar(Usuario usuario) {
        var agora = clock.instant();
        var dados = JwtClaimsSet.builder()
                .subject(usuario.getId().toString())
                .issuedAt(agora)
                .expiresAt(agora.plus(propriedades.jwtValidade()))
                .claim(UsuarioLogado.BARBEARIA, usuario.getBarbeariaId())
                .claim(UsuarioLogado.NOME, usuario.getNome())
                .claim(UsuarioLogado.PAPEL, usuario.getPapel().name());
        if (usuario.getProfissionalId() != null) {
            dados.claim(UsuarioLogado.PROFISSIONAL, usuario.getProfissionalId());
        }
        var cabecalho = JwsHeader.with(MacAlgorithm.HS256).build();
        return codificador.encode(JwtEncoderParameters.from(cabecalho, dados.build())).getTokenValue();
    }

    public ResponseCookie cookie(Usuario usuario) {
        return montarCookie(gerar(usuario)).maxAge(propriedades.jwtValidade()).build();
    }

    public ResponseCookie cookieVazio() {
        return montarCookie("").maxAge(0).build();
    }

    private ResponseCookie.ResponseCookieBuilder montarCookie(String valor) {
        return ResponseCookie.from(COOKIE, valor)
                .httpOnly(true)
                .secure(propriedades.cookieSeguro())
                .sameSite("Lax")
                .path("/");
    }
}
