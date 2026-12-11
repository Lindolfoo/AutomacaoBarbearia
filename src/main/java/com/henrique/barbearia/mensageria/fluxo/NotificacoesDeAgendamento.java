package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.agenda.AgendamentoCancelado;
import com.henrique.barbearia.agenda.AgendamentoCriado;
import com.henrique.barbearia.agenda.AgendamentoView;
import com.henrique.barbearia.agenda.ConsultaAgendaService;
import com.henrique.barbearia.core.barbearia.Barbearia;
import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.cliente.Cliente;
import com.henrique.barbearia.core.cliente.ClienteRepository;
import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.mensageria.envio.EnvioFalhouException;
import com.henrique.barbearia.mensageria.envio.EnvioMensagensService;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Botoes;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Template;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Texto;
import com.henrique.barbearia.shared.ConfiguracaoGeral;
import com.henrique.barbearia.shared.Formatos;
import java.util.List;
import java.util.function.BiConsumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Avisa o cliente depois que a agenda mudou de verdade (após o commit). */
@Slf4j
@Component
@RequiredArgsConstructor
class NotificacoesDeAgendamento {

    static final String TEMPLATE_CANCELAMENTO = "agendamento_cancelado";
    static final String TEMPLATE_ALTERACAO = "agendamento_alterado";

    private final ConsultaAgendaService consulta;
    private final BarbeariaService barbearias;
    private final ClienteRepository clientes;
    private final EnvioMensagensService envio;

    @Async(ConfiguracaoGeral.EXECUTOR_AVISOS)
    @TransactionalEventListener
    void aoCriar(AgendamentoCriado evento) {
        avisar(evento.barbeariaId(), evento.agendamentoId(), (barbearia, h) -> {
            if (evento.remarcado() && !evento.peloCliente()) {
                avisarMudanca(barbearia, h);
                return;
            }
            if (!envio.janelaAberta(h.clienteId())) {
                return; // marcado pelo dono, com o cliente na frente dele ou ao telefone
            }
            envio.enviar(h.clienteId(), new Texto("Pronto, " + h.cliente() + "! "
                    + (evento.remarcado() ? "Mudei para: *" : "Marcado: *")
                    + Formatos.quando(h.inicio(), barbearia.fuso()) + "*, " + h.servico() + " com " + h.profissional()
                    + ", " + Formatos.reais(h.preco()) + ".\n\n" + barbearia.getNome() + "\n" + barbearia.getEndereco()
                    + "\n\n" + (h.lembraremos() ? "Lembro você na véspera. " : "")
                    + "Para remarcar ou cancelar, envie *menu*."));
            boolean nuncaPerguntou = clientes.findById(h.clienteId())
                    .map(Cliente::getConsentimentoMensagens).isEmpty();
            if (nuncaPerguntou) {
                envio.enviar(h.clienteId(), new Botoes(
                        "Posso te chamar por aqui quando estiver na hora de cortar de novo?",
                        Acoes.com(Acoes.CONSENTIMENTO, "sim", "Pode sim"),
                        Acoes.com(Acoes.CONSENTIMENTO, "nao", "Não, obrigado")));
            }
        });
    }

    @Async(ConfiguracaoGeral.EXECUTOR_AVISOS)
    @TransactionalEventListener
    void aoCancelar(AgendamentoCancelado evento) {
        avisar(evento.barbeariaId(), evento.agendamentoId(), (barbearia, h) -> {
            String quando = Formatos.quando(h.inicio(), barbearia.fuso());
            if (evento.peloCliente()) {
                envio.enviar(h.clienteId(), new Botoes("Seu horário de " + quando + " foi cancelado.",
                        Acoes.AGENDAR, Acoes.MEUS_HORARIOS));
                return;
            }
            String texto = "Oi, " + h.cliente() + ". Seu horário na " + barbearia.getNome() + " de " + quando
                    + " foi cancelado pela barbearia. Desculpe o transtorno! Quer marcar outro horário?";
            envio.enviar(h.clienteId(), envio.janelaAberta(h.clienteId())
                    ? new Botoes(texto, Acoes.AGENDAR, Acoes.ATENDENTE)
                    : new Template(TEMPLATE_CANCELAMENTO, List.of(h.cliente(), barbearia.getNome(), quando),
                            List.of(Acoes.AGENDAR), texto));
        });
    }

    /** A barbearia mudou o horário: o cliente precisa saber mesmo que não escreva há dias. */
    private void avisarMudanca(Barbearia barbearia, AgendamentoView h) {
        String quando = Formatos.quando(h.inicio(), barbearia.fuso());
        String texto = "Oi, " + h.cliente() + "! Seu horário na " + barbearia.getNome() + " mudou para " + quando
                + ", com " + h.profissional() + ". Se não puder nesse horário, é só remarcar ou cancelar por aqui.";
        envio.enviar(h.clienteId(), envio.janelaAberta(h.clienteId())
                ? new Botoes(texto, Acoes.MEUS_HORARIOS, Acoes.ATENDENTE)
                : new Template(TEMPLATE_ALTERACAO, List.of(h.cliente(), barbearia.getNome(), quando, h.profissional()),
                        List.of(Acoes.MEUS_HORARIOS), texto));
    }

    private boolean temWhatsapp(AgendamentoView h) {
        return clientes.findById(h.clienteId()).filter(Cliente::temWhatsapp).isPresent();
    }

    private void avisar(long barbeariaId, long agendamentoId, BiConsumer<Barbearia, AgendamentoView> aviso) {
        TenantContext.executarComo(barbeariaId, () -> consulta.buscar(agendamentoId).filter(this::temWhatsapp).ifPresent(h -> {
            try {
                aviso.accept(barbearias.atual(), h);
            } catch (EnvioFalhouException e) {
                log.error("Barbearia {}: aviso do agendamento {} não enviado. {}", barbeariaId, agendamentoId, e.getMessage());
            }
        }));
    }
}
