package com.henrique.barbearia.painel;

import com.henrique.barbearia.core.email.EmailService;
import com.henrique.barbearia.core.seguranca.TokenService;
import com.henrique.barbearia.core.usuario.UsuarioService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequiredArgsConstructor
class EntradaController {

    private final UsuarioService usuarios;
    private final TokenService tokens;
    private final EmailService email;

    @ModelAttribute("recuperarSenha")
    boolean recuperarSenha() {
        return email.disponivel();
    }

    @GetMapping("/")
    String raiz() {
        return "redirect:/painel";
    }

    @GetMapping("/login")
    String login() {
        return "login";
    }

    @PostMapping("/login")
    String entrar(@RequestParam String email, @RequestParam String senha, HttpServletResponse resposta, Model model) {
        var usuario = usuarios.autenticar(email, senha);
        if (usuario.isEmpty()) {
            resposta.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            model.addAttribute("erro", "E-mail ou senha incorretos.");
            model.addAttribute("email", email);
            return "login";
        }
        resposta.addHeader(HttpHeaders.SET_COOKIE, tokens.cookie(usuario.get()).toString());
        return "redirect:/painel";
    }

    @PostMapping("/sair")
    String sair(HttpServletResponse resposta) {
        resposta.addHeader(HttpHeaders.SET_COOKIE, tokens.cookieVazio().toString());
        return "redirect:/login";
    }
}
