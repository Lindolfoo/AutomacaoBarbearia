package com.henrique.barbearia.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.henrique.barbearia.shared.Telefones;
import com.henrique.barbearia.suporte.BaseDeIntegracao;
import org.junit.jupiter.api.Test;

class ClienteTelefoneTest extends BaseDeIntegracao {

    @Test
    void clienteCadastradoNoPainelEReconhecidoQuandoAMetaMandaSemONonoDigito() {
        var loja = criarLoja();
        long doPainel = em(loja, () -> clientes.cadastrar("Caio", "(31) 98765-4321")).getId();

        assertThat(em(loja, () -> clientes.obterOuCriar("553187654321", "BR.1", "Caio P.")).getId()).isEqualTo(doPainel);
        assertThat(em(loja, () -> clientes.cadastrar("Outro nome", "031 98765-4321")).getId()).isEqualTo(doPainel);
        assertThat(em(loja, () -> clientes.obterOuCriar("553187654322", null, "Outro")).getId()).isNotEqualTo(doPainel);
    }

    @Test
    void telefoneFixoNaoGanhaNonoDigito() {
        assertThat(Telefones.comOuSemNonoDigito("551133334444")).isEmpty();
        assertThat(Telefones.comOuSemNonoDigito("5511919904130")).isEmpty();
    }
}
