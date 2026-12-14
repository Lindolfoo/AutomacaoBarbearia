package com.henrique.barbearia.painel;

import com.henrique.barbearia.agenda.CatalogoService;
import com.henrique.barbearia.agenda.ConsultaAgendaService;
import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.cliente.ClienteService;
import com.henrique.barbearia.core.seguranca.UsuarioLogado;
import com.henrique.barbearia.shared.Formatos;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** O dono marca um horário: quem chegou sem hora, ligou ou pediu no balcão. */
@Controller
@RequestMapping("/painel/encaixe")
@RequiredArgsConstructor
class EncaixeController {

    private static final int LETRAS_PARA_BUSCAR = 2;
    private static final int MAXIMO_DE_SUGESTOES = 5;

    private final EncaixeService encaixes;
    private final ClienteService clientes;
    private final CatalogoService catalogo;
    private final ConsultaAgendaService consulta;
    private final BarbeariaService barbearias;
    private final Clock clock;

    @GetMapping
    String abrir(@RequestParam(required = false) Long cliente, @RequestParam(required = false) Long profissional,
                 @RequestParam(required = false) LocalDate dia, @RequestParam(required = false) LocalTime hora,
                 @AuthenticationPrincipal Jwt token, Model model) {
        var usuario = UsuarioLogado.de(token);
        var agora = LocalTime.now(clock.withZone(barbearias.atual().fuso())).truncatedTo(ChronoUnit.MINUTES);
        model.addAttribute("cliente", cliente == null ? null : clientes.buscarPorId(cliente));
        model.addAttribute("profissional", profissional == null ? usuario.profissionalId() : profissional);
        model.addAttribute("dia", dia == null ? consulta.hoje() : dia);
        model.addAttribute("hora", hora == null ? agora : hora);
        model.addAttribute("hoje", consulta.hoje());
        model.addAttribute("profissionais", catalogo.profissionaisAtivos().stream()
                .filter(p -> usuario.podeAlterar(p.getId())).toList());
        model.addAttribute("servicos", catalogo.servicosAtivos());
        return "painel/encaixe";
    }

    /** Clientes parecidos com o nome que está sendo digitado. */
    @GetMapping("/clientes")
    String sugerir(@RequestParam(defaultValue = "") String nome, Model model) {
        model.addAttribute("sugestoes", nome.strip().length() < LETRAS_PARA_BUSCAR ? List.of()
                : clientes.buscar(nome).stream().limit(MAXIMO_DE_SUGESTOES).toList());
        return "painel/encaixe :: sugestoes";
    }

    /** Troca os campos de cliente novo pelo cliente escolhido; sem id, volta aos campos. */
    @GetMapping("/cliente")
    String escolher(@RequestParam(required = false) Long id, Model model) {
        model.addAttribute("cliente", id == null ? null : clientes.buscarPorId(id));
        return "painel/encaixe :: cliente";
    }

    @PostMapping
    String marcar(@RequestParam(required = false) Long clienteId, @RequestParam(required = false) String nome,
                  @RequestParam(required = false) String telefone, @RequestParam long servicoId,
                  @RequestParam long profissionalId, @RequestParam LocalDate dia, @RequestParam LocalTime hora,
                  @AuthenticationPrincipal Jwt token, RedirectAttributes avisos) {
        UsuarioLogado.de(token).exigirAgenda(profissionalId);
        var fuso = barbearias.atual().fuso();
        var marcado = encaixes.encaixar(clienteId, nome, telefone, servicoId, profissionalId,
                dia.atTime(hora).atZone(fuso).toInstant());
        avisos.addFlashAttribute("sucesso", marcado.cliente() + " marcado para "
                + Formatos.diaEHora(marcado.inicio(), fuso) + ", com " + marcado.profissional() + ".");
        return dia.equals(consulta.hoje()) ? "redirect:/painel" : "redirect:/painel/agenda?dia=" + dia;
    }
}
