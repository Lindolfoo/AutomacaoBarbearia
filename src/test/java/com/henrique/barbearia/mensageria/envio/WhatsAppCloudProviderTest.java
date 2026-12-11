package com.henrique.barbearia.mensageria.envio;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Botoes;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Lista;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Opcao;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Template;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Texto;
import com.henrique.barbearia.mensageria.envio.ProvedorMensagens.Destino;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.client.RestClient;

class WhatsAppCloudProviderTest {

    private static final String URL = "/v26.0/123/messages";
    private static final Destino DESTINO = new Destino("123", "5511999990000", "BR.abc");
    private static final String SUCESSO = """
            {"messaging_product":"whatsapp","messages":[{"id":"wamid.ok"}]}""";

    @RegisterExtension
    static final WireMockExtension META = WireMockExtension.newInstance()
            // Sem HTTPS o cliente do JDK tentaria passar para HTTP/2, o que não acontece com a Meta.
            .options(wireMockConfig().dynamicPort().http2PlainDisabled(true)).build();

    @Test
    void textoVaiParaOTelefoneComOTokenDaBarbearia() {
        responder(okJson(SUCESSO));

        assertThat(provedor(META.baseUrl()).enviar(DESTINO, new Texto("Olá"))).isEqualTo("wamid.ok");

        META.verify(1, postRequestedFor(urlEqualTo(URL))
                .withHeader("Authorization", equalTo("Bearer token-da-meta"))
                .withHeader("Content-Type", equalTo("application/json"))
                .withRequestBody(equalToJson("""
                        {"messaging_product":"whatsapp","recipient_type":"individual","to":"5511999990000",
                         "type":"text","text":{"body":"Olá"}}""")));
    }

    @Test
    void semTelefoneUsaOIdDoClienteEmRecipient() {
        conferirCorpo(new Destino("123", null, "BR.abc"), new Texto("Olá"), """
                {"messaging_product":"whatsapp","recipient_type":"individual","recipient":"BR.abc",
                 "type":"text","text":{"body":"Olá"}}""");
    }

    @Test
    void botoesELista() {
        conferirCorpo(DESTINO, new Botoes("Escolha", new Opcao("menu:agendar", "Agendar"), new Opcao("menu:meus", "Meus horários")), """
                {"messaging_product":"whatsapp","recipient_type":"individual","to":"5511999990000","type":"interactive",
                 "interactive":{"type":"button","body":{"text":"Escolha"},"action":{"buttons":[
                   {"type":"reply","reply":{"id":"menu:agendar","title":"Agendar"}},
                   {"type":"reply","reply":{"id":"menu:meus","title":"Meus horários"}}]}}}""");

        conferirCorpo(DESTINO, new Lista("Qual?", "Ver serviços",
                List.of(new Opcao("servico:1", "Corte", "30 min"), new Opcao("servico:2", "Barba"))), """
                {"messaging_product":"whatsapp","recipient_type":"individual","to":"5511999990000","type":"interactive",
                 "interactive":{"type":"list","body":{"text":"Qual?"},"action":{"button":"Ver serviços","sections":[{"rows":[
                   {"id":"servico:1","title":"Corte","description":"30 min"},
                   {"id":"servico:2","title":"Barba"}]}]}}}""");
    }

    @Test
    void templateComParametrosLimposEPayloadDosBotoes() {
        conferirCorpo(DESTINO, new Template("lembrete", List.of("Caio\n  Ávila", " "),
                List.of(new Opcao("confirmar:7", "Confirmo"), new Opcao("cancelar:7", "Cancelar")), "prévia"), """
                {"messaging_product":"whatsapp","recipient_type":"individual","to":"5511999990000","type":"template",
                 "template":{"name":"lembrete","language":{"code":"pt_BR"},"components":[
                   {"type":"body","parameters":[{"type":"text","text":"Caio Ávila"},{"type":"text","text":"-"}]},
                   {"type":"button","sub_type":"quick_reply","index":"0","parameters":[{"type":"payload","payload":"confirmar:7"}]},
                   {"type":"button","sub_type":"quick_reply","index":"1","parameters":[{"type":"payload","payload":"cancelar:7"}]}]}}""");
    }

    @ParameterizedTest
    @ValueSource(ints = {500, 503, 429})
    void repeteQuandoAMetaEstaForaOuPedeParaEsperar(int status) {
        META.stubFor(post(URL).inScenario("queda").whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(status)).willSetStateTo("voltou"));
        META.stubFor(post(URL).inScenario("queda").whenScenarioStateIs("voltou").willReturn(okJson(SUCESSO)));

        assertThat(provedor(META.baseUrl()).enviar(DESTINO, new Texto("Olá"))).isEqualTo("wamid.ok");
        META.verify(2, postRequestedFor(urlEqualTo(URL)));
    }

    @Test
    void desisteDepoisDeTresTentativasComFalhaTemporaria() {
        responder(aResponse().withStatus(500));

        assertThat(falha(META.baseUrl()).isTemporaria()).isTrue();
        META.verify(3, postRequestedFor(urlEqualTo(URL)));
    }

    @Test
    void erroDoPedidoNaoERepetidoENaoVazaOConteudo() {
        responder(aResponse().withStatus(400).withHeader("Content-Type", "application/json")
                .withBody("{\"error\":{\"code\":131047,\"message\":\"Re-engagement message\"}}"));

        var erro = falha(META.baseUrl());

        assertThat(erro.isTemporaria()).isFalse();
        assertThat(erro).hasMessageContaining("131047").hasMessageNotContaining("segredo do cliente");
        META.verify(1, postRequestedFor(urlEqualTo(URL)));
    }

    /**
     * A conexão caiu depois de o pedido ter saído: a Meta pode ter enviado a mensagem. É o mesmo caminho do
     * read timeout, sem precisar esperar os 10 segundos dele.
     */
    @Test
    void naoRepeteQuandoAMensagemPodeTerSaido() {
        responder(aResponse().withFault(Fault.EMPTY_RESPONSE));

        assertThat(falha(META.baseUrl()).isTemporaria()).isFalse();
        META.verify(1, postRequestedFor(urlEqualTo(URL)));
    }

    @Test
    void semConexaoAFalhaETemporaria() {
        assertThat(falha("http://localhost:1").isTemporaria()).isTrue();
    }

    private static EnvioFalhouException falha(String url) {
        return catchThrowableOfType(EnvioFalhouException.class,
                () -> provedor(url).enviar(DESTINO, new Texto("segredo do cliente")));
    }

    private static void conferirCorpo(Destino destino, MensagemSaida mensagem, String json) {
        META.resetAll();
        responder(okJson(SUCESSO));
        provedor(META.baseUrl()).enviar(destino, mensagem);
        META.verify(1, postRequestedFor(urlEqualTo(URL)).withRequestBody(equalToJson(json)));
    }

    private static void responder(ResponseDefinitionBuilder resposta) {
        META.stubFor(post(URL).willReturn(resposta));
    }

    private static WhatsAppCloudProvider provedor(String url) {
        return new WhatsAppCloudProvider(RestClient.builder(), new WhatsAppProperties(
                url, "v26.0", "token-da-meta", "app-secret", "verificacao", "pt_BR", 3, Duration.ofMillis(5)));
    }
}
