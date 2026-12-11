package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.mensageria.envio.EnvioFalhouException;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Template;
import com.henrique.barbearia.mensageria.envio.ProvedorMensagens;
import com.henrique.barbearia.mensageria.envio.ProvedorMensagens.Destino;
import com.henrique.barbearia.shared.ConfiguracaoGeral;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Chama o dono no WhatsApp pessoal, se ele cadastrou um número. O contador do painel aparece de qualquer forma. */
@Slf4j
@Component
@RequiredArgsConstructor
class AvisoAoDono {

    static final String TEMPLATE = "cliente_aguardando";

    private final BarbeariaService barbearias;
    private final ProvedorMensagens provedor;

    @Async(ConfiguracaoGeral.EXECUTOR_AVISOS)
    @TransactionalEventListener
    void aoPedirAtendente(AtendentePedido evento) {
        TenantContext.executarComo(evento.barbeariaId(), () -> {
            var barbearia = barbearias.atual();
            if (barbearia.getTelefoneAvisos() == null) {
                return;
            }
            try {
                provedor.enviar(new Destino(barbearia.getWhatsappPhoneNumberId(), barbearia.getTelefoneAvisos(), null),
                        new Template(TEMPLATE, List.of(evento.cliente(), barbearia.getNome()), List.of(),
                                "Cliente esperando: " + evento.cliente() + " pediu para falar com um atendente da " + barbearia.getNome()
                                        + ". Responda pelo painel, em Conversas."));
            } catch (EnvioFalhouException e) {
                log.error("Barbearia {}: aviso de atendimento não enviado. {}", barbearia.getId(), e.getMessage());
            }
        });
    }
}
