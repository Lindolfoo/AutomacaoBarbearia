package com.henrique.barbearia.painel;

import com.henrique.barbearia.agenda.CatalogoService;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/painel")
@RequiredArgsConstructor
class CadastrosController {

    private final CatalogoService catalogo;

    @GetMapping("/servicos")
    String servicos(Model model) {
        model.addAttribute("servicos", catalogo.servicos());
        return "painel/servicos";
    }

    @PostMapping("/servicos")
    String criarServico(@RequestParam String nome, @RequestParam int duracaoMin, @RequestParam BigDecimal preco,
                        RedirectAttributes avisos) {
        catalogo.criarServico(nome, duracaoMin, preco);
        return salvo(avisos, "servicos");
    }

    @PostMapping("/servicos/{id}")
    String alterarServico(@PathVariable long id, @RequestParam String nome, @RequestParam int duracaoMin,
                          @RequestParam BigDecimal preco, @RequestParam(defaultValue = "false") boolean ativo,
                          RedirectAttributes avisos) {
        catalogo.alterarServico(id, nome, duracaoMin, preco, ativo);
        return salvo(avisos, "servicos");
    }

    private static String salvo(RedirectAttributes avisos, String pagina) {
        avisos.addFlashAttribute("sucesso", "Alterações salvas.");
        return "redirect:/painel/" + pagina;
    }
}
