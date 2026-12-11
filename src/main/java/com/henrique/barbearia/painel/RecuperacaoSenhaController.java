package com.henrique.barbearia.painel;

import com.henrique.barbearia.core.email.EmailService;
import com.henrique.barbearia.core.seguranca.RecuperacaoSenhaService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequiredArgsConstructor
class RecuperacaoSenhaController {

    private final RecuperacaoSenhaService recuperacao;
    private final EmailService email;

    @GetMapping("/esqueci-senha")
    String pedir() {
        return email.disponivel() ? "esqueci-senha" : "redirect:/login";
    }

    /** A resposta é sempre a mesma, para ninguém descobrir quais e-mails têm conta. */
    @PostMapping("/esqueci-senha")
    String enviar(@RequestParam("email") String endereco, RedirectAttributes avisos) {
        if (email.disponivel()) {
            recuperacao.enviarLink(endereco);
            avisos.addFlashAttribute("sucesso",
                    "Se houver uma conta com esse e-mail, o link chega em alguns minutos. Confira também o spam.");
        }
        return "redirect:/login";
    }

    @GetMapping("/nova-senha")
    String escolher(@RequestParam String token, Model model, RedirectAttributes avisos) {
        if (!recuperacao.valido(token)) {
            avisos.addFlashAttribute("erro", "Este link não vale mais. Peça outro em Esqueci minha senha.");
            return "redirect:/login";
        }
        model.addAttribute("token", token);
        return "nova-senha";
    }

    @PostMapping("/nova-senha")
    String trocar(@RequestParam String token, @RequestParam String senha, RedirectAttributes avisos) {
        recuperacao.redefinir(token, senha);
        avisos.addFlashAttribute("sucesso", "Senha trocada. Entre com a nova senha.");
        return "redirect:/login";
    }
}
