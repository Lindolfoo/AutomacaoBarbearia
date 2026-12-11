package com.henrique.barbearia.painel;

import com.henrique.barbearia.core.seguranca.SegurancaProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** A escolha fica no aparelho (cookie): o celular pode ficar claro no balcão e o computador, escuro. */
@Controller
@RequiredArgsConstructor
class TemaController {

    static final String COOKIE = "tema";
    static final String ESCURO = "escuro";
    static final String CLARO = "claro";

    private final SegurancaProperties seguranca;

    @PostMapping("/tema")
    String escolher(@RequestParam String tema, HttpServletRequest requisicao, HttpServletResponse resposta) {
        resposta.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE, valido(tema))
                .httpOnly(true).secure(seguranca.cookieSeguro()).sameSite("Lax").path("/")
                .maxAge(Duration.ofDays(365)).build().toString());
        return Origem.redirecionar(requisicao);
    }

    static String valido(String tema) {
        return CLARO.equals(tema) ? CLARO : ESCURO;
    }
}
