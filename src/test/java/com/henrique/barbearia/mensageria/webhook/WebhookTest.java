package com.henrique.barbearia.mensageria.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.henrique.barbearia.agenda.StatusAgendamento;
import com.henrique.barbearia.mensageria.envio.MensagemSaida;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Botoes;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Lista;
import com.henrique.barbearia.suporte.BaseDeIntegracao;
import com.henrique.barbearia.suporte.Loja;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class WebhookTest extends BaseDeIntegracao {

    private static final String URL = "/webhook/whatsapp";

    private Loja loja;
    private String telefone;

    @BeforeEach
    void criarBarbearia() {
        loja = criarLoja();
        telefone = novoTelefone();
    }

    @Test
    void textoRecebeOMenuComONomeDoPerfil() throws Exception {
        assertThat(entregar(texto("oi"))).isEqualTo(200);

        assertThat(respostas()).singleElement().isInstanceOf(Botoes.class);
        assertThat(respostas().getFirst().resumo()).contains("Caio Ávila", loja.nome());
        assertThat(jdbc.queryForObject("""
                SELECT m.conteudo FROM mensagem m JOIN conversa c ON c.id = m.conversa_id JOIN cliente k ON k.id = c.cliente_id
                WHERE k.telefone = ? AND m.direcao = 'ENTRADA'
                """, String.class, telefone)).isEqualTo("oi");
    }

    @Test
    void toqueEmBotaoEEmListaAvancamAConversa() throws Exception {
        entregar(mensagem("""
                "type":"interactive","interactive":{"type":"button_reply","button_reply":{"id":"menu:agendar","title":"Agendar"}}
                """));
        assertThat(((Lista) respostas().getLast()).corpo()).contains("serviço");

        entregar(mensagem("""
                "type":"interactive","interactive":{"type":"list_reply","list_reply":{"id":"servico:%d","title":"Corte","description":"30 min"}}
                """.formatted(loja.corte())));
        assertThat(((Lista) respostas().getLast()).corpo()).contains("Com quem");
    }

    @Test
    void botaoDoTemplateDeLembreteConfirmaOHorario() throws Exception {
        entregar(texto("oi"));
        long cliente = jdbc.queryForObject("SELECT id FROM cliente WHERE telefone = ?", Long.class, telefone);
        long id = agendar(loja, cliente, loja.corte(), loja.ana(), marco(3, 10, 0)).id();

        entregar(mensagem("""
                "type":"button","button":{"payload":"confirmar:%d","text":"Confirmo"}
                """.formatted(id)));

        assertThat(agendamento(loja, id).status()).isEqualTo(StatusAgendamento.CONFIRMADO);
        assertThat(respostas().getLast().resumo()).contains("Te esperamos amanhã às");
    }

    @Test
    void mensagemRepetidaPelaMetaERespondidaUmaVez() throws Exception {
        String corpo = texto("oi");

        // Duas sem esperar a primeira terminar, e mais uma depois.
        postar(corpo, assinar(corpo));
        postar(corpo, assinar(corpo));
        aguardarProcessamento();
        assertThat(entregar(corpo)).isEqualTo(200);

        assertThat(respostas()).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cliente WHERE telefone = ?", Integer.class, telefone)).isEqualTo(1);
    }

    @Test
    void primeirasMensagensSimultaneasNaoDuplicamOCliente() throws Exception {
        for (int i = 0; i < 4; i++) {
            String corpo = texto("oi");
            postar(corpo, assinar(corpo));
        }
        aguardarProcessamento();

        assertThat(respostas()).hasSize(4);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cliente WHERE telefone = ?", Integer.class, telefone)).isEqualTo(1);
    }

    /** Com "qualquer um", o segundo toque caberia no outro profissional se as mensagens não entrassem em fila. */
    @Test
    void toqueDuploNoHorarioMarcaUmaVezSo() throws Exception {
        var contato = novoContato(loja, "Caio");
        telefone = contato.telefone();
        contato.tocaNoId("menu:agendar");
        contato.toca("Corte", "Qualquer um", "ter, 03/03");

        String horario = contato.opcoesNaTela().getFirst().id();

        for (int i = 0; i < 2; i++) {
            String corpo = mensagem("""
                    "type":"interactive","interactive":{"type":"list_reply","list_reply":{"id":"%s","title":"09:00"}}
                    """.formatted(horario));
            postar(corpo, assinar(corpo));
        }
        aguardarProcessamento();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM agendamento WHERE barbearia_id = ?", Integer.class, loja.id()))
                .isEqualTo(1);
    }

    @Test
    void assinaturaInvalidaOuAusenteERecusadaSemProcessar() throws Exception {
        String corpo = texto("oi");
        String deOutroCorpo = assinar(texto("outra mensagem"));

        assertThat(postar(corpo, null)).isEqualTo(401);
        assertThat(postar(corpo, deOutroCorpo)).isEqualTo(401);
        assertThat(postar(corpo, "sha256=nao-e-hexadecimal")).isEqualTo(401);
        assertThat(postar(corpo, assinar(corpo).substring("sha256=".length()))).isEqualTo(401);

        aguardarProcessamento();
        assertThat(respostas()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cliente WHERE telefone = ?", Integer.class, telefone)).isZero();
    }

    @Test
    void jsonInvalidoERecusadoEEventoDesconhecidoEIgnorado() throws Exception {
        assertThat(entregar("{\"entry\": [")).isEqualTo(400);
        assertThat(entregar("{}")).isEqualTo(200);
        assertThat(entregar("""
                {"entry":[{"changes":[{"field":"account_update","value":{"event":"VERIFIED_ACCOUNT"}}]}]}""")).isEqualTo(200);
        assertThat(entregar(texto("oi").replace(loja.numero(), "numero-sem-barbearia"))).isEqualTo(200);
        assertThat(respostas()).isEmpty();
    }

    @Test
    void doisClientesNoMesmoWebhookFicamCadaUmComOSeuNome() throws Exception {
        String outro = novoTelefone();
        String idNaMeta = "BR." + UUID.randomUUID();
        entregar("""
                {"entry":[{"changes":[{"field":"messages","value":{"metadata":{"phone_number_id":"%s"},
                  "contacts":[{"profile":{"name":"Caio"},"wa_id":"%s"},{"profile":{"name":"Davi"},"wa_id":"%s"},
                              {"profile":{"name":"Enzo"},"user_id":"%s"}],
                  "messages":[{"id":"%s","from":"%3$s","type":"text","text":{"body":"oi"}},
                              {"id":"%s","from_user_id":"%4$s","type":"text","text":{"body":"oi"}},
                              {"id":"%s","from":"%2$s","type":"text","text":{"body":"oi"}}]}}]}]}
                """.formatted(loja.numero(), telefone, outro, idNaMeta, novoId(), novoId(), novoId()));

        assertThat(provedor.recebidasPor(loja, telefone).getFirst().resumo()).contains("Oi, Caio!");
        assertThat(provedor.recebidasPor(loja, outro).getFirst().resumo()).contains("Oi, Davi!");
        assertThat(provedor.recebidasPor(loja, idNaMeta).getFirst().resumo()).contains("Oi, Enzo!");
    }

    @Test
    void reacaoEAvisoDoSistemaNaoAbremOMenuMasFotoAbre() throws Exception {
        entregar(mensagem("\"type\":\"reaction\",\"reaction\":{\"message_id\":\"wamid.x\",\"emoji\":\"👍\"}"));
        entregar(mensagem("\"type\":\"system\",\"system\":{\"body\":\"mudou de número\"}"));
        entregar(mensagem("\"type\":\"unsupported\",\"errors\":[{\"code\":131051}]"));
        assertThat(respostas()).isEmpty();

        entregar(mensagem("\"type\":\"image\",\"image\":{\"id\":\"1\"}"));
        assertThat(respostas()).hasSize(1);
    }

    @Test
    void verificacaoDevolveODesafioSoComOTokenCerto() throws Exception {
        var certa = mvc.perform(get(URL).param("hub.mode", "subscribe").param("hub.challenge", "12345")
                .param("hub.verify_token", TOKEN_VERIFICACAO)).andReturn().getResponse();
        assertThat(certa.getStatus()).isEqualTo(200);
        assertThat(certa.getContentAsString()).isEqualTo("12345");

        var errada = mvc.perform(get(URL).param("hub.mode", "subscribe").param("hub.challenge", "12345")
                .param("hub.verify_token", "chute")).andReturn().getResponse();
        assertThat(errada.getStatus()).isEqualTo(403);
        assertThat(errada.getContentAsString()).doesNotContain("12345");
    }

    @Test
    void clienteSemTelefoneEAtendidoPeloIdEDepoisCompletado() throws Exception {
        String idNaMeta = "BR." + UUID.randomUUID();
        String conteudo = "\"type\":\"text\",\"text\":{\"body\":\"oi\"}";
        entregar(webhook("\"messages\":[{\"id\":\"%s\",\"from_user_id\":\"%s\",%s}]".formatted(novoId(), idNaMeta, conteudo)));

        var enviada = provedor.enviadasPela(loja).getFirst();
        assertThat(enviada.destino().telefone()).isNull();
        assertThat(enviada.destino().whatsappUserId()).isEqualTo(idNaMeta);

        entregar(webhook("\"messages\":[{\"id\":\"%s\",\"from\":\"%s\",\"from_user_id\":\"%s\",%s}]"
                .formatted(novoId(), telefone, idNaMeta, conteudo)));
        assertThat(jdbc.queryForList("SELECT telefone FROM cliente WHERE barbearia_id = ?", String.class, loja.id()))
                .containsExactly(telefone);
    }

    @Test
    void statusDeEntregaSoAvanca() throws Exception {
        entregar(texto("oi"));
        String id = provedor.enviadasPela(loja).getFirst().id();

        assertThat(statusDepoisDe(id, "sent")).isEqualTo("ENVIADA");
        assertThat(statusDepoisDe(id, "delivered")).isEqualTo("ENTREGUE");
        assertThat(statusDepoisDe(id, "read")).isEqualTo("LIDA");
        assertThat(statusDepoisDe(id, "delivered")).as("aviso fora de ordem").isEqualTo("LIDA");

        entregar(texto("oi"));
        assertThat(statusDepoisDe(provedor.enviadasPela(loja).getLast().id(), "failed")).isEqualTo("FALHOU");
    }

    /** A Meta costuma mandar os dois avisos juntos quando o cliente está com a conversa aberta. */
    @Test
    void avisosDeEntregueELidaNoMesmoWebhookTerminamEmLida() throws Exception {
        for (int i = 0; i < 10; i++) {
            entregar(texto("oi"));
        }
        for (var enviada : provedor.enviadasPela(loja)) {
            entregar(webhook("""
                    "statuses":[{"id":"%1$s","status":"delivered"},{"id":"%1$s","status":"read"}]""".formatted(enviada.id())));
        }

        assertThat(jdbc.queryForList("SELECT status FROM mensagem WHERE barbearia_id = ? AND direcao = 'SAIDA'",
                String.class, loja.id())).hasSize(10).containsOnly("LIDA");
    }

    private String statusDepoisDe(String id, String aviso) throws Exception {
        assertThat(entregar(webhook("\"statuses\":[{\"id\":\"%s\",\"status\":\"%s\",\"recipient_id\":\"%s\"}]"
                .formatted(id, aviso, telefone)))).isEqualTo(200);
        return jdbc.queryForObject("SELECT status FROM mensagem WHERE whatsapp_message_id = ?", String.class, id);
    }

    private List<MensagemSaida> respostas() {
        return provedor.recebidasPor(loja, telefone);
    }

    private String texto(String corpo) {
        return mensagem("\"type\":\"text\",\"text\":{\"body\":\"" + corpo + "\"}");
    }

    private String mensagem(String conteudo) {
        return webhook("\"messages\":[{\"id\":\"%s\",\"from\":\"%s\",\"timestamp\":\"1772449200\",%s}]"
                .formatted(novoId(), telefone, conteudo));
    }

    private String webhook(String valor) {
        return """
                {"object":"whatsapp_business_account","entry":[{"id":"1","changes":[{"field":"messages","value":{
                  "messaging_product":"whatsapp",
                  "metadata":{"display_phone_number":"551130000000","phone_number_id":"%s"},
                  "contacts":[{"profile":{"name":"Caio Ávila"},"wa_id":"%s"}],
                  %s}}]}]}""".formatted(loja.numero(), telefone, valor);
    }

    private static String novoId() {
        return "wamid." + UUID.randomUUID();
    }

    private int entregar(String corpo) throws Exception {
        int status = postar(corpo, assinar(corpo));
        aguardarProcessamento();
        return status;
    }

    private int postar(String corpo, String assinatura) throws Exception {
        var requisicao = post(URL).contentType(MediaType.APPLICATION_JSON).content(corpo.getBytes(StandardCharsets.UTF_8));
        if (assinatura != null) {
            requisicao.header("X-Hub-Signature-256", assinatura);
        }
        return mvc.perform(requisicao).andReturn().getResponse().getStatus();
    }

    private static String assinar(String corpo) throws Exception {
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(APP_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(corpo.getBytes(StandardCharsets.UTF_8)));
    }
}
