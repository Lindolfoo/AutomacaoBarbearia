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

    @GetMapping("/profissionais")
    String profissionais(Model model) {
        model.addAttribute("profissionais", catalogo.profissionais());
        return "painel/profissionais";
    }

    @PostMapping("/profissionais")
    String criarProfissional(@RequestParam String nome, RedirectAttributes avisos) {
        catalogo.criarProfissional(nome);
        return salvo(avisos, "profissionais");
    }

    @PostMapping("/profissionais/{id}")
    String alterarProfissional(@PathVariable long id, @RequestParam String nome,
                               @RequestParam(defaultValue = "false") boolean ativo, RedirectAttributes avisos) {
        long horariosFuturos = catalogo.alterarProfissional(id, nome, ativo);
        String destino = salvo(avisos, "profissionais");
        if (!ativo && horariosFuturos > 0) {
            avisos.addFlashAttribute("sucesso", "Profissional desativado. Ele ainda tem " + horariosFuturos
                    + " horário(s) marcado(s), que continuam valendo. Cancele na agenda se ele não for atender.");
        }
        return destino;
    }

    private static String salvo(RedirectAttributes avisos, String pagina) {
        avisos.addFlashAttribute("sucesso", "Alterações salvas.");
        return "redirect:/painel/" + pagina;
    }
}
