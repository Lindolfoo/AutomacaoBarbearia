package com.henrique.barbearia.core.usuario;

import com.henrique.barbearia.core.tenant.EntidadeDoTenant;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Usuario extends EntidadeDoTenant {

    private String nome;
    private String email;
    private String senhaHash;
    @Enumerated(EnumType.STRING)
    private Papel papel;
    private Instant senhaAlteradaEm;

    public Usuario(String nome, String email, String senhaHash, Papel papel, Instant agora) {
        this.nome = nome;
        this.email = email;
        trocarSenha(senhaHash, agora);
        this.papel = papel;
    }

    /** Invalida as sessões abertas. O token guarda a emissão em segundos, por isso o truncamento. */
    final void trocarSenha(String novoHash, Instant agora) {
        this.senhaHash = novoHash;
        this.senhaAlteradaEm = agora.truncatedTo(ChronoUnit.SECONDS);
    }
}
