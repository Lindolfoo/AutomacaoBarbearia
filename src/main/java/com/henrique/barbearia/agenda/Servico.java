package com.henrique.barbearia.agenda;

import com.henrique.barbearia.core.tenant.EntidadeDoTenant;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import jakarta.persistence.Entity;
import java.math.BigDecimal;
import java.time.Duration;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Servico extends EntidadeDoTenant {

    private String nome;
    private int duracaoMin;
    private BigDecimal preco;
    private boolean ativo = true;

    public Servico(String nome, int duracaoMin, BigDecimal preco) {
        alterar(nome, duracaoMin, preco, true);
    }

    public final void alterar(String nome, int duracaoMin, BigDecimal preco, boolean ativo) {
        if (nome == null || nome.isBlank() || nome.strip().length() > 60) {
            throw new RegraDeNegocioException("Informe o nome do serviço, com até 60 caracteres.");
        }
        if (duracaoMin < 5 || duracaoMin > 480) {
            throw new RegraDeNegocioException("A duração deve ficar entre 5 minutos e 8 horas.");
        }
        if (preco == null || preco.signum() < 0 || preco.scale() > 2 || preco.compareTo(new BigDecimal("99999")) > 0) {
            throw new RegraDeNegocioException("Informe um preço válido, com até 2 casas decimais.");
        }
        this.nome = nome.strip();
        this.duracaoMin = duracaoMin;
        this.preco = preco;
        this.ativo = ativo;
    }

    public Duration duracao() {
        return Duration.ofMinutes(duracaoMin);
    }
}
