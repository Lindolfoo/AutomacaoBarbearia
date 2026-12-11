package com.henrique.barbearia.mensageria.simulador;

import com.henrique.barbearia.core.barbearia.BarbeariaRepository;
import com.henrique.barbearia.mensageria.fluxo.MensagemRecebida;
import com.henrique.barbearia.mensageria.fluxo.ProcessadorMensagens;
import com.henrique.barbearia.mensageria.simulador.ProvedorSimulado.Balao;
import io.swagger.v3.oas.annotations.Hidden;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Conversa com o robô pelo navegador, no papel do cliente. Não existe fora do perfil dev. */
@Hidden
@Controller
@Profile("dev")
@ConditionalOnProperty(name = "app.whatsapp.provedor", havingValue = "simulado")
@RequestMapping("/dev/simulador")
@RequiredArgsConstructor
class SimuladorController {

    private final ProvedorSimulado provedor;
    private final ProcessadorMensagens processador;
    private final BarbeariaRepository barbearias;

    @GetMapping
    String abrir(@RequestParam(defaultValue = "5511900000001") String telefone, Model model) {
        return tela(telefone, model, "simulador");
    }

    @GetMapping("/mensagens")
    String mensagens(@RequestParam String telefone, Model model) {
        return tela(telefone, model, "simulador :: mensagens");
    }

    @PostMapping
    String enviar(@RequestParam String telefone, @RequestParam String texto,
                  @RequestParam(required = false) String acao, Model model) {
        var barbearia = barbearias.findByAtivoTrueOrderById().getFirst();
        provedor.registrar(telefone, new Balao(true, texto, List.of()));
        processador.processar(new MensagemRecebida(barbearia.getWhatsappPhoneNumberId(), "sim." + UUID.randomUUID(),
                telefone, null, "Cliente " + telefone.substring(Math.max(0, telefone.length() - 4)), texto, acao));
        model.addAttribute("enviou", acao == null);
        return tela(telefone, model, "simulador :: mensagens");
    }

    private String tela(String telefone, Model model, String visao) {
        model.addAttribute("telefone", telefone);
        model.addAttribute("nome", barbearias.findByAtivoTrueOrderById().getFirst().getNome());
        model.addAttribute("baloes", provedor.conversa(telefone));
        return visao;
    }
}
