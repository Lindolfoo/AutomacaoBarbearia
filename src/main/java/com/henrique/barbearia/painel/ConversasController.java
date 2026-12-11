package com.henrique.barbearia.painel;

import com.henrique.barbearia.mensageria.conversa.ConversaService;
import com.henrique.barbearia.mensageria.envio.EnvioMensagensService;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Texto;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequestMapping("/painel/conversas")
@RequiredArgsConstructor
class ConversasController {

    private final ConversaService conversas;
    private final EnvioMensagensService envio;

    @GetMapping
    String listar(Model model) {
        model.addAttribute("conversas", conversas.recentes());
        return "painel/conversas";
    }

    /** Número de clientes esperando atendimento, consultado de tempos em tempos pelo sino. */
    @GetMapping("/aguardando")
    String aguardando() {
        return "fragmentos/layout :: sino";
    }

    @GetMapping("/{id}")
    String abrir(@PathVariable long id, Model model) {
        carregar(id, model);
        return "painel/conversa";
    }

    @GetMapping("/{id}/mensagens")
    String mensagens(@PathVariable long id, Model model) {
        carregar(id, model);
        return "painel/conversa :: mensagens";
    }

    /** Responder assume a conversa: sem isso o robô e o atendente falariam ao mesmo tempo. */
    @PostMapping("/{id}/responder")
    String responder(@PathVariable long id, @RequestParam String texto) {
        var conversa = conversas.buscar(id);
        if (texto.isBlank()) {
            throw new RegraDeNegocioException("Escreva uma mensagem.");
        }
        if (!conversa.janelaAberta()) {
            throw new RegraDeNegocioException("O WhatsApp só permite responder até 24 h depois da última mensagem do cliente.");
        }
        conversas.pausar(id);
        envio.enviar(conversa.clienteId(), new Texto(texto.strip()));
        return "redirect:/painel/conversas/" + id;
    }

    @PostMapping("/{id}/retomar")
    String retomar(@PathVariable long id) {
        conversas.retomar(id);
        return "redirect:/painel/conversas/" + id;
    }

    private void carregar(long id, Model model) {
        model.addAttribute("conversa", conversas.buscar(id));
        model.addAttribute("mensagens", conversas.mensagens(id));
    }
}
