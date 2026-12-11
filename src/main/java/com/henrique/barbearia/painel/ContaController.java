package com.henrique.barbearia.painel;

import com.henrique.barbearia.core.seguranca.TokenService;
import com.henrique.barbearia.core.seguranca.UsuarioLogado;
import com.henrique.barbearia.core.usuario.UsuarioService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/painel/conta")
@RequiredArgsConstructor
class ContaController {

    private final UsuarioService usuarios;
    private final TokenService tokens;

    @GetMapping
    String abrir() {
        return "painel/conta";
    }

    @PostMapping("/senha")
    String trocarSenha(@AuthenticationPrincipal Jwt token, @RequestParam String senhaAtual,
                       @RequestParam String novaSenha, RedirectAttributes avisos, HttpServletResponse resposta) {
        var usuario = usuarios.trocarSenha(UsuarioLogado.de(token).id(), senhaAtual, novaSenha);
        resposta.addHeader(HttpHeaders.SET_COOKIE, tokens.cookie(usuario).toString());
        avisos.addFlashAttribute("sucesso", "Senha alterada. Os outros aparelhos foram desconectados.");
        return "redirect:/painel/conta";
    }
}
