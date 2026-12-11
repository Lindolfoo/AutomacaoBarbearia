package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.agenda.AgendamentoCancelado;
import com.henrique.barbearia.agenda.AgendamentoCriado;
import com.henrique.barbearia.agenda.ConsultaAgendaService;
import com.henrique.barbearia.core.barbearia.Barbearia;
import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.mensageria.envio.EnvioFalhouException;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Template;
import com.henrique.barbearia.mensageria.envio.ProvedorMensagens;
import com.henrique.barbearia.mensageria.envio.ProvedorMensagens.Destino;
import com.henrique.barbearia.shared.ConfiguracaoGeral;
import com.henrique.barbearia.shared.Formatos;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Avisa o dono no WhatsApp pessoal, se ele cadastrou um número. O sino do painel aparece de qualquer forma. */
@Slf4j
@Component
@RequiredArgsConstructor
class AvisoAoDono {

    static final String TEMPLATE_ATENDENTE = "cliente_aguardando";
    static final String TEMPLATE_AGENDA = "aviso_agenda";

    private final BarbeariaService barbearias;
    private final ConsultaAgendaService consulta;
    private final ProvedorMensagens provedor;

    @Async(ConfiguracaoGeral.EXECUTOR_AVISOS)
    @TransactionalEventListener
    void aoPedirAtendente(AtendentePedido evento) {
        TenantContext.executarComo(evento.barbeariaId(), () -> {
            var barbearia = barbearias.atual();
            avisar(barbearia, new Template(TEMPLATE_ATENDENTE, List.of(evento.cliente(), barbearia.getNome()), List.of(),
                    "Cliente esperando: " + evento.cliente() + " pediu para falar com um atendente da "
                            + barbearia.getNome() + ". Responda pelo painel, em Conversas."));
        });
    }

    @Async(ConfiguracaoGeral.EXECUTOR_AVISOS)
    @TransactionalEventListener(condition = "#evento.peloCliente()")
    void aoMarcar(AgendamentoCriado evento) {
        avisarAgenda(evento.barbeariaId(), evento.agendamentoId(), evento.remarcado() ? "mudou para" : "marcou");
    }

    @Async(ConfiguracaoGeral.EXECUTOR_AVISOS)
    @TransactionalEventListener(condition = "#evento.peloCliente()")
    void aoCancelar(AgendamentoCancelado evento) {
        avisarAgenda(evento.barbeariaId(), evento.agendamentoId(), "cancelou");
    }

    private void avisarAgenda(long barbeariaId, long agendamentoId, String oQueFez) {
        TenantContext.executarComo(barbeariaId, () -> {
            var barbearia = barbearias.atual();
            if (!barbearia.isAvisarAgenda()) {
                return;
            }
            consulta.buscar(agendamentoId).ifPresent(h -> {
                String quando = Formatos.quando(h.inicio(), barbearia.fuso());
                avisar(barbearia, new Template(TEMPLATE_AGENDA,
                        List.of(barbearia.getNome(), h.cliente(), oQueFez, quando, h.servico(), h.profissional()), List.of(),
                        "Agenda da " + barbearia.getNome() + ": " + h.cliente() + " " + oQueFez + " o horário de " + quando
                                + ". Serviço: " + h.servico() + ", com " + h.profissional() + "."));
            });
        });
    }

    private void avisar(Barbearia barbearia, Template mensagem) {
        if (barbearia.getTelefoneAvisos() == null) {
            return;
        }
        try {
            provedor.enviar(new Destino(barbearia.getWhatsappPhoneNumberId(), barbearia.getTelefoneAvisos(), null), mensagem);
        } catch (EnvioFalhouException e) {
            log.error("Barbearia {}: aviso {} ao dono não enviado. {}", barbearia.getId(), mensagem.nome(), e.getMessage());
        }
    }
}
