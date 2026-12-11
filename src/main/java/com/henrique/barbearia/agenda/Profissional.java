package com.henrique.barbearia.agenda;

import com.henrique.barbearia.core.tenant.EntidadeDoTenant;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import jakarta.persistence.Entity;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Profissional extends EntidadeDoTenant {

    private String nome;
    private boolean ativo = true;
    private boolean horarioProprio;

    public Profissional(String nome) {
        alterar(nome, true);
    }

    public final void alterar(String nome, boolean ativo) {
        if (nome == null || nome.isBlank() || nome.strip().length() > 60) {
            throw new RegraDeNegocioException("Informe o nome do profissional, com até 60 caracteres.");
        }
        this.nome = nome.strip();
        this.ativo = ativo;
    }

    void usarHorarioProprio(boolean proprio) {
        this.horarioProprio = proprio;
    }
}
