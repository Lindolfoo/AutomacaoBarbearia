package com.henrique.barbearia.painel;

import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.barbearia.BarbeariaService.DiaDeFuncionamento;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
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

    record LinhaDeFuncionamento(DayOfWeek dia, String nome, boolean aberto, LocalTime abre, LocalTime fecha,
                                LocalTime intervaloInicio, LocalTime intervaloFim) {
    }

    private static final List<String> NOMES = List.of("Segunda", "Terça", "Quarta", "Quinta", "Sexta", "Sábado", "Domingo");

    private final BarbeariaService barbearias;

    @GetMapping
    String abrir(Model model) {
        var atuais = barbearias.funcionamento();
        model.addAttribute("dias", Arrays.stream(DayOfWeek.values()).map(dia -> {
            var h = atuais.get(dia);
            String nome = NOMES.get(dia.ordinal());
            return h == null
                    ? new LinhaDeFuncionamento(dia, nome, false, LocalTime.of(9, 0), LocalTime.of(19, 0), null, null)
                    : new LinhaDeFuncionamento(dia, nome, true, h.getAbre(), h.getFecha(),
                            h.getIntervaloInicio(), h.getIntervaloFim());
        }).toList());
        return "painel/ajustes";
    }

    @PostMapping("/geral")
    String geral(@RequestParam String nome, @RequestParam String endereco,
                 @RequestParam(required = false) String telefoneAvisos, @RequestParam int passoAgendaMin,
                 @RequestParam int diasReativacao, @RequestParam int horasPausaHumano, RedirectAttributes avisos) {
        barbearias.configurar(nome, endereco, telefoneAvisos, passoAgendaMin, diasReativacao, horasPausaHumano);
        return salvo(avisos);
    }

    /** Cada dia chega em campos com o nome do dia como prefixo: {@code MONDAY.abre}, {@code MONDAY.fecha}... */
    @PostMapping("/funcionamento")
    String funcionamento(@RequestParam Map<String, String> campos, RedirectAttributes avisos) {
        barbearias.alterarFuncionamento(Arrays.stream(DayOfWeek.values()).map(dia -> new DiaDeFuncionamento(
                dia, campos.containsKey(dia + ".aberto"),
                hora(campos, dia + ".abre"), hora(campos, dia + ".fecha"),
                hora(campos, dia + ".intervaloInicio"), hora(campos, dia + ".intervaloFim"))).toList());
        return salvo(avisos);
    }

    private static LocalTime hora(Map<String, String> campos, String nome) {
        String valor = campos.get(nome);
        try {
            return valor == null || valor.isBlank() ? null : LocalTime.parse(valor);
        } catch (DateTimeParseException e) {
            throw new RegraDeNegocioException("Horário inválido: " + valor);
        }
    }

    private static String salvo(RedirectAttributes avisos) {
        avisos.addFlashAttribute("sucesso", "Alterações salvas.");
        return "redirect:/painel/ajustes";
    }
}
