package com.henrique.barbearia.suporte;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Guarda cookies, sessão e o token CSRF da última página aberta, como um navegador de verdade. */
public class Navegador {

    private static final Pattern CSRF = Pattern.compile("<meta name=\"csrf\" content=\"([^\"]+)\"");

    private final MockMvc mvc;
    private final String ip;
    private final Map<String, Cookie> cookies = new HashMap<>();
    private MockHttpSession sessao;
    private String csrf;
    private String pagina;

    Navegador(MockMvc mvc, String ip) {
        this.mvc = mvc;
        this.ip = ip;
    }

    public Navegador entrar(String email, String senha) throws Exception {
        abrir("/login");
        enviar("/login", "email", email, "senha", senha);
        return this;
    }

    public MockHttpServletResponse abrir(String url) throws Exception {
        var resposta = executar(get(url));
        pagina = url;
        resposta.setDefaultCharacterEncoding(StandardCharsets.UTF_8.name());
        var token = CSRF.matcher(resposta.getContentAsString(StandardCharsets.UTF_8));
        if (token.find()) {
            csrf = token.group(1);
        }
        return resposta;
    }

    /** O que se lê na tela, sem marcação. */
    public String texto(String url) throws Exception {
        return abrir(url).getContentAsString().replaceAll("(?s)<(head|svg).*?</\\1>|<!--.*?-->|<[^>]+>", " ")
                .replace("&amp;", "&").replace('\u00a0', ' ').replaceAll("\\s+", " ");
    }

    /** Envia um formulário com o token CSRF da última página aberta. */
    public MockHttpServletResponse enviar(String url, String... campos) throws Exception {
        return executar(formulario(url, campos));
    }

    /** Botão com hx-post: a resposta é só um pedaço da página, então o token continua o mesmo. */
    public MockHttpServletResponse enviarHtmx(String url, String... campos) throws Exception {
        return executar(formulario(url, campos).header("HX-Request", "true"));
    }

    public MockHttpServletResponse enviarSemCsrf(String url, String... campos) throws Exception {
        csrf = null;
        return enviar(url, campos);
    }

    public Cookie cookie(String nome) {
        return cookies.get(nome);
    }

    private MockHttpServletRequestBuilder formulario(String url, String... campos) {
        var requisicao = post(url);
        for (int i = 0; i < campos.length; i += 2) {
            requisicao.param(campos[i], campos[i + 1]);
        }
        if (pagina != null) {
            requisicao.header("Referer", "http://localhost" + pagina);
        }
        if (csrf != null) {
            requisicao.param("_csrf", csrf);
        }
        return requisicao;
    }

    private MockHttpServletResponse executar(MockHttpServletRequestBuilder requisicao) throws Exception {
        requisicao.with(r -> {
            r.setRemoteAddr(ip);
            return r;
        });
        if (!cookies.isEmpty()) {
            requisicao.cookie(cookies.values().toArray(Cookie[]::new));
        }
        if (sessao != null && !sessao.isInvalid()) {
            requisicao.session(sessao);
        }
        var resultado = mvc.perform(requisicao).andReturn();
        sessao = (MockHttpSession) resultado.getRequest().getSession(false);
        for (var cookie : resultado.getResponse().getCookies()) {
            if (cookie.getMaxAge() == 0) {
                cookies.remove(cookie.getName());
            } else {
                cookies.put(cookie.getName(), cookie);
            }
        }
        return resultado.getResponse();
    }
}
