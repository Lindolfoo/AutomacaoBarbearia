package com.henrique.barbearia.painel;

import com.henrique.barbearia.agenda.AvisosService;
import com.henrique.barbearia.agenda.ConsultaAgendaService;
import com.henrique.barbearia.core.seguranca.UsuarioLogado;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** O sino: o que os clientes fizeram na agenda. O barbeiro vê só o que é dele. */
@Controller
@RequestMapping("/painel/avisos")
@RequiredArgsConstructor
class AvisosController {

    private final AvisosService avisos;
    private final ConsultaAgendaService consulta;

    @GetMapping
    String listar(@AuthenticationPrincipal Jwt token, Model model) {
        var usuario = UsuarioLogado.de(token);
        model.addAttribute("vistosAte", avisos.marcarComoVistos(usuario.id()));
        model.addAttribute("avisos", avisos.recentes(usuario.profissionalId()));
        model.addAttribute("hoje", consulta.hoje());
        return "painel/avisos";
    }

    /** Consultado de tempos em tempos pelo próprio sino. */
    @GetMapping("/sino")
    String sino() {
        return "fragmentos/layout :: sino";
    }
}
