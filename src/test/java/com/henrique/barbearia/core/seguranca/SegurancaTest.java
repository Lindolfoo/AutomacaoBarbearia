package com.henrique.barbearia.core.seguranca;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.henrique.barbearia.agenda.StatusAgendamento;
import com.henrique.barbearia.suporte.BaseDeIntegracao;
import com.henrique.barbearia.suporte.Loja;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionOperations;

class SegurancaTest extends BaseDeIntegracao {

    @Autowired TransactionOperations transacao;

    private Loja loja;

    @BeforeEach
    void criarBarbearia() {
        loja = criarLoja();
    }

    @Test
    void loginDoPainelGuardaOTokenEmCookieProtegido() throws Exception {
        var navegador = novoNavegador();
        assertThat(navegador.abrir("/painel").getRedirectedUrl()).isEqualTo("/login");

        navegador.abrir("/login");
        var recusado = navegador.enviar("/login", "email", loja.dono().getEmail(), "senha", "errada");
        assertThat(recusado.getStatus()).isEqualTo(401);
        assertThat(recusado.getContentAsString()).contains("E-mail ou senha incorretos.");
        assertThat(navegador.cookie(TokenService.COOKIE)).isNull();

        var aceito = navegador.enviar("/login", "email", " " + loja.dono().getEmail().toUpperCase(), "senha", SENHA);
        assertThat(aceito.getRedirectedUrl()).isEqualTo("/painel");
        assertThat(aceito.getHeaders("Set-Cookie")).anyMatch(c -> c.startsWith(TokenService.COOKIE)
                && c.contains("HttpOnly") && c.contains("Secure") && c.contains("SameSite=Lax"));
        assertThat(navegador.abrir("/painel").getStatus()).isEqualTo(200);

        navegador.enviar("/sair");
        assertThat(navegador.abrir("/painel").getRedirectedUrl()).isEqualTo("/login");
    }

    @Test
    void apiExigeTokenNoCabecalho() throws Exception {
        String corpo = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"senha\":\"%s\"}".formatted(loja.dono().getEmail(), SENHA))
                        .with(r -> {
                            r.setRemoteAddr("10.9.9.9");
                            return r;
                        }))
                .andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String token = corpo.replaceAll(".*\"token\":\"([^\"]+)\".*", "$1");

        chamarApi(token).andExpect(status().isOk());
        mvc.perform(get("/api/agendamentos").param("dia", "2026-03-03")).andExpect(status().isUnauthorized());

        // O cookie do painel não serve na API, que não tem proteção CSRF.
        var navegador = novoNavegador().entrar(loja.dono().getEmail(), SENHA);
        assertThat(navegador.abrir("/api/agendamentos?dia=2026-03-03").getStatus()).isEqualTo(401);
    }

    @Test
    void tokenExpiradoOuAssinadoComOutraChaveERecusado() throws Exception {
        String token = tokens.gerar(loja.dono());
        chamarApi(token).andExpect(status().isOk());
        chamarApi(falsificar("outro-segredo-qualquer-com-mais-de-32-caracteres")).andExpect(status().isUnauthorized());

        relogio.avancar(Duration.ofHours(2).plusSeconds(1));
        chamarApi(token).andExpect(status().isUnauthorized());
    }

    @Test
    void sessaoDoPainelSeRenovaDuranteOUsoEExpiraParada() throws Exception {
        var navegador = novoNavegador().entrar(loja.dono().getEmail(), SENHA);
        for (int i = 0; i < 3; i++) {
            relogio.avancar(Duration.ofMinutes(90));
            assertThat(navegador.abrir("/painel").getStatus()).isEqualTo(200);
        }

        relogio.avancar(Duration.ofHours(2).plusSeconds(1));
        assertThat(navegador.abrir("/painel").getRedirectedUrl()).isEqualTo("/login");
        // Botão HTMX: um redirecionamento comum colocaria a tela de login dentro da lista.
        var htmx = navegador.enviarHtmx("/painel/agendamentos/1/concluir", "dia", "2026-03-03");
        assertThat(htmx.getStatus()).isEqualTo(401);
        assertThat(htmx.getHeader("HX-Redirect")).isEqualTo("/login");
    }

    @Test
    void desativarABarbeariaDerrubaASessaoNaHora() throws Exception {
        String token = tokens.gerar(loja.dono());
        var navegador = novoNavegador().entrar(loja.dono().getEmail(), SENHA);
        jdbc.update("UPDATE barbearia SET ativo = false WHERE id = ?", loja.id());

        chamarApi(token).andExpect(status().isUnauthorized());
        assertThat(navegador.abrir("/painel").getRedirectedUrl()).isEqualTo("/login");
        navegador.abrir("/login");
        assertThat(navegador.enviar("/login", "email", loja.dono().getEmail(), "senha", SENHA).getStatus()).isEqualTo(401);
    }

    @Test
    void trocarASenhaDerrubaAsOutrasSessoesMasNaoADeQuemTrocou() throws Exception {
        String token = tokens.gerar(loja.dono());
        var celular = novoNavegador().entrar(loja.dono().getEmail(), SENHA);
        var computador = novoNavegador().entrar(loja.dono().getEmail(), SENHA);
        var barbeiro = novoNavegador().entrar(loja.barbeiro().getEmail(), SENHA);
        relogio.avancar(Duration.ofMinutes(1));

        computador.abrir("/painel/conta");
        computador.enviar("/painel/conta/senha", "senhaAtual", "errada", "novaSenha", "nova-senha-1");
        assertThat(computador.abrir("/painel/conta").getContentAsString()).contains("A senha atual não confere.");
        assertThat(celular.abrir("/painel").getStatus()).as("nada mudou ainda").isEqualTo(200);

        computador.enviar("/painel/conta/senha", "senhaAtual", SENHA, "novaSenha", "nova-senha-1");
        assertThat(computador.abrir("/painel/conta").getContentAsString()).contains("Senha alterada.");

        assertThat(celular.abrir("/painel").getRedirectedUrl()).isEqualTo("/login");
        chamarApi(token).andExpect(status().isUnauthorized());
        assertThat(barbeiro.abrir("/painel").getStatus()).as("outro usuário da mesma barbearia").isEqualTo(200);
        assertThat(novoNavegador().entrar(loja.dono().getEmail(), SENHA).abrir("/painel").getStatus()).isEqualTo(302);
        assertThat(novoNavegador().entrar(loja.dono().getEmail(), "nova-senha-1").abrir("/painel").getStatus()).isEqualTo(200);
    }

    @Test
    void postSemCsrfERecusadoEOTokenDaPaginaServeParaVariosEnvios() throws Exception {
        var navegador = novoNavegador().entrar(loja.dono().getEmail(), SENHA);
        navegador.abrir("/painel");
        // Dois botões da mesma página aberta, sem recarregar.
        for (int hora = 14; hora <= 15; hora++) {
            assertThat(navegador.enviar("/painel/bloqueios", "inicio", "2026-03-03T%d:00".formatted(hora),
                    "fim", "2026-03-03T%d:00".formatted(hora + 1)).getStatus()).as("bloqueio das %dh", hora).isEqualTo(302);
        }
        assertThat(bloqueios()).isEqualTo(4); // dois períodos, dois profissionais

        assertThat(navegador.enviarSemCsrf("/painel/bloqueios", "inicio", "2026-03-03T16:00", "fim", "2026-03-03T17:00")
                .getStatus()).isEqualTo(403);
        assertThat(bloqueios()).isEqualTo(4);
        assertThat(novoNavegador().enviarSemCsrf("/login", "email", loja.dono().getEmail(), "senha", SENHA).getStatus())
                .isEqualTo(403);
    }

    @Test
    void profissionalVeAAgendaMasNaoOsCadastros() throws Exception {
        var navegador = novoNavegador().entrar(loja.barbeiro().getEmail(), SENHA);
        assertThat(navegador.abrir("/painel/conversas").getStatus()).isEqualTo(200);
        assertThat(navegador.abrir("/painel").getContentAsString()).doesNotContain("/painel/resumo");

        for (String pagina : List.of("/painel/servicos", "/painel/profissionais", "/painel/ajustes", "/painel/clientes",
                "/painel/resumo")) {
            assertThat(navegador.abrir(pagina).getStatus()).as(pagina).isEqualTo(403);
        }
        navegador.abrir("/painel");
        assertThat(navegador.enviar("/painel/servicos", "nome", "Novo", "duracaoMin", "30", "preco", "1").getStatus())
                .isEqualTo(403);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM servico WHERE barbearia_id = ?", Integer.class, loja.id()))
                .isEqualTo(2);
    }

    @Test
    void barbeiroNaoAlcancaContatosNemPrecosPorOutrosCaminhos() throws Exception {
        String telefone = em(loja, () -> clientes.cadastrar("Caio Prado", "(11) 97777-1234")).getTelefone();
        long id = jdbc.queryForObject("SELECT id FROM cliente WHERE barbearia_id = ?", Long.class, loja.id());
        chamarApi(tokens.gerar(loja.barbeiro())).andExpect(status().isForbidden());

        var barbeiro = novoNavegador().entrar(loja.barbeiro().getEmail(), SENHA);
        var dono = novoNavegador().entrar(loja.dono().getEmail(), SENHA);
        assertThat(telefone).isEqualTo("5511977771234");
        for (String pagina : List.of("/painel/encaixe/clientes?nome=caio", "/painel/encaixe/cliente?id=" + id,
                "/painel/encaixe?cliente=" + id)) {
            assertThat(barbeiro.abrir(pagina).getContentAsString()).as(pagina).contains("Caio Prado", "final 1234").doesNotContain("97777");
            assertThat(dono.abrir(pagina).getContentAsString()).as(pagina).contains("(11) 97777-1234");
        }
    }

    @Test
    void paginaDePrivacidadeEPublicaEExplicaComoApagarOsDados() throws Exception {
        var visitante = novoNavegador();
        assertThat(visitante.abrir("/login").getContentAsString()).contains("href=\"/privacidade\"");
        assertThat(visitante.texto("/privacidade"))
                .contains("apagar seus dados", "Envie atendente", "fale com quem mantém o sistema: (11) 90000-1234");
        assertThat(visitante.enviar("/tema", "tema", "claro").getRedirectedUrl()).isEqualTo("/privacidade");
    }

    @Test
    void limitaTentativasDeLoginPorIp() throws Exception {
        var atacante = novoNavegador();
        atacante.abrir("/login");
        for (int i = 0; i < 10; i++) {
            assertThat(atacante.enviar("/login", "email", loja.dono().getEmail(), "senha", "chute" + i).getStatus()).isEqualTo(401);
        }

        var bloqueada = atacante.enviar("/login", "email", loja.dono().getEmail(), "senha", SENHA);
        assertThat(bloqueada.getStatus()).isEqualTo(429);
        assertThat(bloqueada.getHeader("Retry-After")).isEqualTo("60");
        assertThat(novoNavegador().entrar(loja.dono().getEmail(), SENHA).abrir("/painel").getStatus()).isEqualTo(200);
    }

    @Test
    void anonimizarApagaOsDadosPessoaisEMantemOHistorico() throws Exception {
        var caio = novoContato(loja, "Caio Sigiloso");
        caio.digita("meu endereço é secreto");
        long cliente = jdbc.queryForObject("SELECT id FROM cliente WHERE telefone = ?", Long.class, caio.telefone());
        long passado = agendar(loja, cliente, loja.corte(), loja.ana(), marco(2, 9, 0)).id();
        long futuro = agendar(loja, cliente, loja.corte(), loja.ana(), marco(4, 9, 0)).id();
        relogio.avancar(Duration.ofHours(2));
        executarEm(loja, () -> agenda.encerrar(passado, StatusAgendamento.CONCLUIDO));
        aguardarProcessamento();
        int recebidas = caio.recebidas().size();

        var navegador = novoNavegador().entrar(loja.dono().getEmail(), SENHA);
        assertThat(navegador.abrir("/painel/clientes").getContentAsString()).contains("Caio Sigiloso");
        assertThat(navegador.enviar("/painel/clientes/" + cliente + "/anonimizar").getRedirectedUrl())
                .isEqualTo("/painel/clientes");
        assertThat(navegador.abrir("/painel/clientes").getContentAsString())
                .contains("Dados pessoais apagados.").doesNotContain("Caio Sigiloso", "Cliente removido");

        var linha = jdbc.queryForMap("SELECT * FROM cliente WHERE id = ?", cliente);
        assertThat(linha.toString()).doesNotContain("Caio", caio.telefone());
        assertThat(linha).containsEntry("consentimento_mensagens", false).containsEntry("anonimizado", true);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM conversa WHERE barbearia_id = ?", Integer.class, loja.id())).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mensagem WHERE barbearia_id = ?", Integer.class, loja.id())).isZero();
        assertThat(agendamento(loja, passado).status()).isEqualTo(StatusAgendamento.CONCLUIDO);
        assertThat(agendamento(loja, futuro).status()).isEqualTo(StatusAgendamento.CANCELADO);
        aguardarProcessamento();
        assertThat(caio.recebidas()).as("não é avisado").hasSize(recebidas);

        // Se voltar a escrever, é um cliente novo.
        caio.digita("oi");
        assertThat(jdbc.queryForObject("SELECT id FROM cliente WHERE telefone = ?", Long.class, caio.telefone()))
                .isNotEqualTo(cliente);
    }

    /** Sem a trava, a conversa renasceria com o conteúdo da mensagem presa a um cliente já anonimizado. */
    @Test
    void mensagemQueChegaDuranteAAnonimizacaoViraClienteNovo() {
        var caio = novoContato(loja, "Caio");
        caio.digita("oi");
        long antigo = jdbc.queryForObject("SELECT id FROM cliente WHERE telefone = ?", Long.class, caio.telefone());

        var mensagem = new AtomicReference<CompletableFuture<?>>();
        executarEm(loja, () -> transacao.executeWithoutResult(t -> {
            clientes.anonimizar(antigo);
            mensagem.set(CompletableFuture.runAsync(() -> caio.digita("cheguei")));
            assertThatThrownBy(() -> mensagem.get().get(300, TimeUnit.MILLISECONDS)).as("espera a anonimização")
                    .isInstanceOf(TimeoutException.class);
        }));
        mensagem.get().join();

        assertThat(jdbc.queryForObject("SELECT id FROM cliente WHERE telefone = ?", Long.class, caio.telefone()))
                .isNotEqualTo(antigo);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM conversa WHERE cliente_id = ?", Integer.class, antigo)).isZero();
    }

    private int bloqueios() {
        return jdbc.queryForObject("SELECT count(*) FROM bloqueio_agenda WHERE barbearia_id = ?", Integer.class, loja.id());
    }

    private ResultActions chamarApi(String token) throws Exception {
        return mvc.perform(get("/api/agendamentos").param("dia", "2026-03-03").header("Authorization", "Bearer " + token));
    }

    private String falsificar(String segredo) throws Exception {
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), new JWTClaimsSet.Builder()
                .subject(loja.dono().getId().toString())
                .issueTime(Date.from(relogio.instant()))
                .expirationTime(Date.from(relogio.instant().plus(Duration.ofHours(1))))
                .claim("barbearia", loja.id()).claim("nome", "Dono").claim("papel", "DONO").build());
        jwt.sign(new MACSigner(segredo));
        return jwt.serialize();
    }
}
