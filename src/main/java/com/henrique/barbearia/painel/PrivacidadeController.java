package com.henrique.barbearia.painel;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Página pública exigida pela Meta e pela LGPD: quais dados guardamos e como pedir para apagar. */
@Controller
class PrivacidadeController {

    private final String contato;

    /** @param contato e-mail ou telefone de quem responde pelos dados; vazio = só o WhatsApp da barbearia */
    PrivacidadeController(@Value("${app.contato-privacidade}") String contato) {
        this.contato = contato.strip();
    }

    @GetMapping("/privacidade")
    String privacidade(Model model) {
        model.addAttribute("contato", contato);
        return "privacidade";
    }
}
