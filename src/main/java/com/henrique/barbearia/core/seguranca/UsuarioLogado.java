package com.henrique.barbearia.core.seguranca;

import com.henrique.barbearia.core.usuario.Papel;
import com.henrique.barbearia.shared.RegraDeNegocioException;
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

    /** O dono mexe em toda a agenda; o barbeiro, só na dele. Nulo = todos os profissionais. */
    public boolean podeAlterar(Long agendaDoProfissional) {
        return dono() || (agendaDoProfissional != null && agendaDoProfissional.equals(profissionalId));
    }

    /** Tem alguma agenda em que pode marcar: o dono, ou o barbeiro ligado a um cadastro. */
    public boolean temAgenda() {
        return dono() || profissionalId != null;
    }

    public void exigirAgenda(Long agendaDoProfissional) {
        if (!podeAlterar(agendaDoProfissional)) {
            throw new RegraDeNegocioException("Você só pode alterar a sua própria agenda.");
        }
    }
}
