package com.henrique.barbearia.core.seguranca;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.henrique.barbearia.suporte.BaseDeIntegracao;
import com.henrique.barbearia.suporte.CorreioFalso;
import com.henrique.barbearia.suporte.Loja;
import com.henrique.barbearia.suporte.Navegador;
import java.time.Duration;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class RecuperacaoSenhaTest extends BaseDeIntegracao {

    private static final Pattern LINK = Pattern.compile("https://agenda\\.teste\\.local(/nova-senha\\?token=\\S+)");

    @Autowired CorreioFalso correio;
    private Loja loja;
    private Navegador visitante;

    @BeforeEach
    void criarBarbearia() {
        loja = criarLoja();
        visitante = novoNavegador();
    }

    @Test
    void linkRecebidoPorEmailTrocaASenhaUmaSoVez() throws Exception {
        var celular = novoNavegador().entrar(loja.dono().getEmail(), SENHA);
        assertThat(visitante.abrir("/login").getContentAsString()).contains("href=\"/esqueci-senha\"");
        String link = pedirLink(" " + loja.dono().getEmail().toUpperCase());
        relogio.avancar(Duration.ofMinutes(29));

        assertThat(visitante.texto(link)).contains("Crie uma senha nova");
        String token = link.substring(link.indexOf('=') + 1);
        assertThat(visitante.enviar("/nova-senha", "token", token, "senha", "curta").getRedirectedUrl()).isEqualTo(link);
        assertThat(visitante.texto(link)).contains("A senha deve ter de 8 a 72 caracteres.");
        assertThat(visitante.enviar("/nova-senha", "token", token, "senha", "nova-senha-1").getRedirectedUrl()).isEqualTo("/login");
        assertThat(visitante.texto("/login")).contains("Entre com a nova senha.");

        assertThat(celular.abrir("/painel").getRedirectedUrl()).as("quem estava conectado sai").isEqualTo("/login");
        assertThat(novoNavegador().entrar(loja.dono().getEmail(), SENHA).abrir("/painel").getStatus()).isEqualTo(302);
        assertThat(novoNavegador().entrar(loja.dono().getEmail(), "nova-senha-1").abrir("/painel").getStatus()).isEqualTo(200);

        assertThat(visitante.abrir(link).getRedirectedUrl()).as("já usado").isEqualTo("/login");
        visitante.abrir("/login");
        visitante.enviar("/nova-senha", "token", token, "senha", "invasao-123");
        assertThat(novoNavegador().entrar(loja.dono().getEmail(), "nova-senha-1").abrir("/painel").getStatus()).isEqualTo(200);
    }

    @Test
    void linkVencidoOuForjadoNaoFunciona() throws Exception {
        String sessao = tokens.gerar(loja.dono());
        assertThat(visitante.abrir("/nova-senha?token=" + sessao).getRedirectedUrl()).as("token de login").isEqualTo("/login");
        assertThat(visitante.abrir("/nova-senha?token=abc").getRedirectedUrl()).isEqualTo("/login");

        assertThat(visitante.texto("/login")).contains("Este link não vale mais.");

        String link = pedirLink(loja.dono().getEmail());
        String token = link.substring(link.indexOf('=') + 1);
        assertThat(mvc.perform(get("/api/agendamentos").param("dia", "2026-03-03").header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getStatus()).as("link não vale como login").isEqualTo(401);
        relogio.avancar(Duration.ofMinutes(31));
        assertThat(visitante.abrir(link).getRedirectedUrl()).isEqualTo("/login");
    }

    @Test
    void emailDesconhecidoRecebeAMesmaRespostaEPedidoRepetidoNaoEnviaDeNovo() throws Exception {
        String conhecido = pedir(loja.dono().getEmail());
        assertThat(pedir("ninguem@teste.local")).isEqualTo(conhecido).contains("Se houver uma conta com esse e-mail");
        assertThat(correio.recebidosPor("ninguem@teste.local")).isEmpty();
        pedir(loja.dono().getEmail());
        assertThat(correio.recebidosPor(loja.dono().getEmail())).hasSize(1);
    }

    @Test
    void falhaNoServidorDeEmailPermiteTentarDeNovo() throws Exception {
        correio.falharNoProximoEnvio();
        pedir(loja.barbeiro().getEmail());
        assertThat(correio.recebidosPor(loja.barbeiro().getEmail())).isEmpty();
        assertThat(pedirLink(loja.barbeiro().getEmail())).isNotBlank();
    }

    @Test
    void pedidosTemLimitePorIp() throws Exception {
        visitante.abrir("/esqueci-senha");
        int status = 0;
        for (int i = 0; i < 11; i++) {
            status = visitante.enviar("/esqueci-senha", "email", "x" + i + "@teste.local").getStatus();
        }
        assertThat(status).isEqualTo(429);
    }

    private String pedir(String email) throws Exception {
        visitante.abrir("/esqueci-senha");
        visitante.enviar("/esqueci-senha", "email", email);
        aguardarProcessamento();
        return visitante.texto("/login");
    }

    private String pedirLink(String email) throws Exception {
        pedir(email);
        var link = LINK.matcher(correio.recebidosPor(email.strip().toLowerCase()).getLast().getText());
        assertThat(link.find()).isTrue();
        return link.group(1);
    }
}
