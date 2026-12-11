package com.henrique.barbearia.cadastro;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.cadastro-inicial")
public record CadastroInicialProperties(String email, String senha, String nomeDono, String barbearia, String telefone,
                                        String endereco, String phoneNumberId, String logo,
                                        List<String> profissionais, List<ServicoInicial> servicos) {

    public record ServicoInicial(String nome, int duracaoMin, BigDecimal preco) {
    }

    public CadastroInicialProperties {
        profissionais = profissionais == null ? List.of() : profissionais;
        servicos = servicos == null ? List.of() : servicos;
    }

    public boolean informado() {
        return email != null && !email.isBlank();
    }
}
