package com.henrique.barbearia.painel;

import com.henrique.barbearia.core.barbearia.BarbeariaService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/painel/ajustes")
@RequiredArgsConstructor
class AjustesController {

    private final BarbeariaService barbearias;

    @GetMapping
    String abrir(Model model) {
        model.addAttribute("dias", ExpedienteForm.linhas(barbearias.expedientes()));
        return "painel/ajustes";
    }

    @PostMapping("/geral")
    String geral(@RequestParam String nome, @RequestParam String endereco,
                 @RequestParam(required = false) String telefoneAvisos,
                 @RequestParam(defaultValue = "false") boolean avisarAgenda, @RequestParam int passoAgendaMin,
                 @RequestParam int diasReativacao, @RequestParam int horasPausaHumano, RedirectAttributes avisos) {
        barbearias.configurar(nome, endereco, telefoneAvisos, avisarAgenda, passoAgendaMin, diasReativacao, horasPausaHumano);
        return salvo(avisos);
    }

    @PostMapping("/funcionamento")
    String funcionamento(@RequestParam Map<String, String> campos, RedirectAttributes avisos) {
        barbearias.alterarFuncionamento(ExpedienteForm.ler(campos));
        return salvo(avisos);
    }

    private static String salvo(RedirectAttributes avisos) {
        avisos.addFlashAttribute("sucesso", "Alterações salvas.");
        return "redirect:/painel/ajustes";
    }
}
