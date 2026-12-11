package com.henrique.barbearia.core.seguranca;

import com.henrique.barbearia.core.usuario.Papel;
import org.springframework.security.oauth2.jwt.Jwt;

/** Dados do usuário que viajam no token. */
public record UsuarioLogado(long id, long barbeariaId, String nome, Papel papel) {

    static final String BARBEARIA = "barbearia";
    static final String NOME = "nome";
    static final String PAPEL = "papel";

    public static UsuarioLogado de(Jwt token) {
        return new UsuarioLogado(
                Long.parseLong(token.getSubject()),
                ((Number) token.getClaim(BARBEARIA)).longValue(),
                token.getClaimAsString(NOME),
                Papel.valueOf(token.getClaimAsString(PAPEL)));
    }

    public boolean dono() {
        return papel == Papel.DONO;
    }
}
