package com.henrique.barbearia.painel;

import static org.assertj.core.api.Assertions.assertThat;

import com.henrique.barbearia.suporte.BaseDeIntegracao;
import com.henrique.barbearia.suporte.Loja;
import com.henrique.barbearia.suporte.Navegador;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Login próprio do barbeiro, criado pelo dono. */
class AcessoDoProfissionalTest extends BaseDeIntegracao {

    private Loja loja;
    private Navegador dono;
    private String ana;
    private String email;

    @BeforeEach
    void entrar() throws Exception {
        loja = criarLoja();
        dono = novoNavegador().entrar(loja.dono().getEmail(), SENHA);
        ana = "/painel/profissionais/" + loja.ana();
        email = "ana" + loja.id() + "@teste.local";
        dono.abrir(ana);
    }

    @Test
    void barbeiroEntraEVeAPropriaAgendaPrimeiro() throws Exception {
        agendar(loja, criarCliente(loja, "Caio"), loja.corte(), loja.ana(), marco(2, 9, 0));
        agendar(loja, criarCliente(loja, "Davi"), loja.corte(), loja.beto(), marco(2, 9, 0));
        assertThat(dono.texto(ana)).contains("Criar acesso").doesNotContain("Remover acesso");
        dono.enviar(ana + "/acesso", "email", " " + email + " ", "senha", "tesoura-1");
        assertThat(dono.texto(ana)).contains("Acesso criado. Passe o e-mail e a senha para Ana.", email, "Remover acesso")
                .doesNotContain("tesoura-1");

        var barbeiro = novoNavegador().entrar(email, "tesoura-1");
        assertThat(barbeiro.texto("/painel")).contains("1 agendado", "Caio").doesNotContain("Davi", "previsto");
        assertThat(barbeiro.abrir("/painel").getContentAsString()).as("ao atualizar sozinha, mantém o filtro")
                .contains("hx-get=\"/painel?profissional=" + loja.ana() + "\"");
        assertThat(barbeiro.texto("/painel?profissional=0")).contains("2 agendados", "Caio", "Davi");
        assertThat(barbeiro.abrir("/painel?profissional=0").getContentAsString()).contains("hx-get=\"/painel?profissional=0\"");
        assertThat(barbeiro.abrir(ana).getStatus()).isEqualTo(403);
        assertThat(dono.texto("/painel")).contains("2 agendados", "Caio", "Davi");
    }

    @Test
    void trocarASenhaOuRemoverOAcessoDerrubaASessao() throws Exception {
        dono.enviar(ana + "/acesso", "email", email, "senha", "tesoura-1");
        var barbeiro = novoNavegador().entrar(email, "tesoura-1");
        relogio.avancar(Duration.ofMinutes(1));

        dono.abrir(ana);
        dono.enviar(ana + "/acesso/senha", "senha", "curta");
        assertThat(dono.texto(ana)).contains("A senha deve ter de 8 a 72 caracteres.");
        assertThat(barbeiro.abrir("/painel").getStatus()).isEqualTo(200);
        dono.enviar(ana + "/acesso/senha", "senha", "tesoura-2");
        assertThat(barbeiro.abrir("/painel").getRedirectedUrl()).isEqualTo("/login");

        barbeiro.entrar(email, "tesoura-2");
        assertThat(barbeiro.abrir("/painel").getStatus()).isEqualTo(200);
        dono.enviar(ana + "/acesso/remover");
        assertThat(barbeiro.abrir("/painel").getRedirectedUrl()).isEqualTo("/login");
    }

    @Test
    void desativarOProfissionalTiraOAcesso() throws Exception {
        dono.enviar(ana + "/acesso", "email", email, "senha", "tesoura-1");
        var barbeiro = novoNavegador().entrar(email, "tesoura-1");
        assertThat(barbeiro.abrir("/painel").getStatus()).isEqualTo(200);
        dono.abrir(ana);
        dono.enviar(ana, "nome", "Ana"); // sem "ativo" = desativa
        assertThat(barbeiro.abrir("/painel").getRedirectedUrl()).isEqualTo("/login");
        assertThat(dono.texto(ana)).contains("Reative o profissional para criar um acesso.");
        dono.enviar(ana + "/acesso", "email", email, "senha", "tesoura-4");
        assertThat(dono.texto(ana)).contains("Reative o profissional antes");
    }

    @Test
    void emailRepetidoOuInvalidoERecusado() throws Exception {
        for (String invalido : new String[] {loja.dono().getEmail().toUpperCase(), "sem-arroba", "a@b", "a b@teste.local"}) {
            dono.enviar(ana + "/acesso", "email", invalido, "senha", "tesoura-1");
            assertThat(dono.texto(ana)).as(invalido).containsAnyOf("Esse e-mail já está em uso.", "Confira o e-mail.");
        }
        dono.enviar(ana + "/acesso", "email", email, "senha", "tesoura-1");
        dono.abrir(ana);
        dono.enviar(ana + "/acesso", "email", "outro" + email, "senha", "tesoura-1");
        assertThat(dono.texto(ana)).contains("já tem acesso");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM usuario WHERE barbearia_id = ?", Integer.class, loja.id())).isEqualTo(3);
    }

    @Test
    void donoDeOutraBarbeariaNaoMexeNoAcesso() throws Exception {
        dono.enviar(ana + "/acesso", "email", email, "senha", "tesoura-1");
        var intruso = novoNavegador().entrar(criarLoja().dono().getEmail(), SENHA);
        intruso.abrir("/painel");
        intruso.enviar(ana + "/acesso/remover");
        intruso.enviar(ana + "/acesso/senha", "senha", "invasao-1");
        intruso.enviar("/painel/profissionais/" + loja.beto() + "/acesso", "email", "x" + email, "senha", "invasao-1");
        assertThat(intruso.abrir(ana).getRedirectedUrl()).isEqualTo("/painel");
        assertThat(novoNavegador().entrar(email, "tesoura-1").abrir("/painel").getStatus()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM usuario WHERE barbearia_id = ?", Integer.class, loja.id())).isEqualTo(3);
    }
}
