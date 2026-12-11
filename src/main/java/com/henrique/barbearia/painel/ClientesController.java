package com.henrique.barbearia.painel;

import com.henrique.barbearia.agendador.ReativacaoService;
import com.henrique.barbearia.agenda.ConsultaAgendaService;
import com.henrique.barbearia.core.cliente.ClienteService;
import com.henrique.barbearia.mensageria.conversa.ConversaService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/painel/clientes")
@RequiredArgsConstructor
class ClientesController {

    private final ClienteService clientes;
    private final ConsultaAgendaService consulta;
    private final ConversaService conversas;
    private final ReativacaoService reativacao;
    private final Clock clock;

    @GetMapping
    String listar(@RequestParam(defaultValue = "") String busca,
                  @RequestHeader(name = "HX-Request", required = false) String htmx, Model model) {
        model.addAttribute("busca", busca);
        model.addAttribute("clientes", clientes.buscar(busca));
        return htmx == null ? "painel/clientes" : "painel/clientes :: lista";
    }

    @GetMapping("/{id}")
    String ficha(@PathVariable long id, Model model) {
        model.addAttribute("cliente", clientes.buscarPorId(id));
        model.addAttribute("visitas", consulta.visitasDoCliente(id));
        model.addAttribute("conversaId", conversas.idDoCliente(id).orElse(null));
        model.addAttribute("hoje", consulta.hoje());
        model.addAttribute("agora", clock.instant());
        return "painel/cliente";
    }

    @PostMapping("/{id}/preferencias")
    String preferencias(@PathVariable long id, @RequestParam String preferencias, RedirectAttributes avisos) {
        clientes.anotarPreferencias(id, preferencias);
        avisos.addFlashAttribute("sucesso", "Preferências salvas.");
        return "redirect:/painel/clientes/" + id;
    }

    @PostMapping("/{id}/convidar")
    String convidar(@PathVariable long id, HttpServletRequest requisicao, RedirectAttributes avisos) {
        reativacao.convidarAgora(id);
        avisos.addFlashAttribute("sucesso", "Convite enviado.");
        return Origem.redirecionar(requisicao);
    }

    @PostMapping("/{id}/anonimizar")
    String anonimizar(@PathVariable long id, RedirectAttributes avisos) {
        clientes.anonimizar(id);
        avisos.addFlashAttribute("sucesso", "Dados pessoais apagados.");
        return "redirect:/painel/clientes";
    }
}
