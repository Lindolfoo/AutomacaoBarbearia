package com.henrique.barbearia.core.seguranca;

import com.henrique.barbearia.core.usuario.Papel;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Dados do usuário que viajam no token.
 *
 * @param profissionalId cadastro do barbeiro que entrou; nulo para o dono
 */
public record UsuarioLogado(long id, long barbeariaId, String nome, Papel papel, Long profissionalId) {

    static final String BARBEARIA = "barbearia";
    static final String NOME = "nome";
    static final String PAPEL = "papel";
    static final String PROFISSIONAL = "profissional";

    public static UsuarioLogado de(Jwt token) {
        return new UsuarioLogado(
                Long.parseLong(token.getSubject()),
                ((Number) token.getClaim(BARBEARIA)).longValue(),
                token.getClaimAsString(NOME),
                Papel.valueOf(token.getClaimAsString(PAPEL)),
                token.getClaim(PROFISSIONAL) instanceof Number id ? id.longValue() : null);
    }

    public boolean dono() {
        return papel == Papel.DONO;
    }
}
