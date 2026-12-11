package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.agenda.AgendaService;
import com.henrique.barbearia.agenda.AgendamentoView;
import com.henrique.barbearia.agenda.ConsultaAgendaService;
import com.henrique.barbearia.core.cliente.ClienteService;
import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.mensageria.conversa.ContextoConversa;
import com.henrique.barbearia.mensageria.conversa.Conversa;
import com.henrique.barbearia.mensageria.conversa.EstadoConversa;
import com.henrique.barbearia.mensageria.envio.MensagemSaida;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Botoes;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Lista;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Opcao;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Texto;
import com.henrique.barbearia.shared.Formatos;
import com.henrique.barbearia.shared.NaoEncontradoException;
import java.time.Clock;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** O que funciona em qualquer etapa: menu, atendente, PARAR e os botões de um horário já marcado. */
@Component
@RequiredArgsConstructor
class AcoesGlobais {

    private static final Set<String> PARAR = Set.of("parar", "pare", "sair", "stop", "descadastrar");
    private static final Set<String> MENU = Set.of("menu", "inicio", "voltar", "recomecar");
    private static final Set<String> AGENDAR = Set.of("agendar", "marcar", "marcar horario", "agendar horario");
    private static final Set<String> MEUS_HORARIOS = Set.of("meus horarios", "cancelar", "remarcar", "desmarcar");
    /** Com a conversa na mão do atendente, isto funciona sem tirar a conversa dele. */
    private static final Set<String> PERMITIDAS_EM_PAUSA = Set.of(Acoes.CONFIRMAR, Acoes.CANCELAR, Acoes.CONSENTIMENTO);
    /** Nestes o cliente escolheu o robô de novo. Inclui o "Remarcar" do lembrete, que pode chegar durante a pausa. */
    private static final Set<String> DEVOLVEM_AO_ROBO = Set.of(Acoes.MENU, Acoes.REMARCAR, Acoes.VER_AGENDAMENTO);

    private final AgendaService agenda;
    private final ConsultaAgendaService consulta;
    private final ClienteService clientes;
    private final ApplicationEventPublisher eventos;
    private final Clock clock;

    boolean permitidaEmPausa(MensagemRecebida m) {
        return m.digitada()
                ? PARAR.contains(Textos.normalizar(m.texto()))
                : PERMITIDAS_EM_PAUSA.stream().anyMatch(prefixo -> m.valorDe(prefixo).isPresent());
    }

    boolean devolveAoRobo(MensagemRecebida m) {
        return m.digitada()
                ? MENU.contains(Textos.normalizar(m.texto()))
                : !Acoes.ATENDENTE.id().equals(m.acao())
                        && DEVOLVEM_AO_ROBO.stream().anyMatch(prefixo -> m.valorDe(prefixo).isPresent());
    }

    /** Vazio = a mensagem é da etapa atual. */
    Optional<Passo> tratar(Atendimento a, Conversa conversa, MensagemRecebida m) {
        return m.digitada() ? tratarTexto(a, conversa, m) : tratarBotao(a, conversa, m);
    }

    private Optional<Passo> tratarTexto(Atendimento a, Conversa conversa, MensagemRecebida m) {
        String texto = Textos.normalizar(m.texto());
        if (PARAR.contains(texto)) {
            return Optional.of(consentir(a, conversa, false));
        }
        if (texto.matches(".*\\b(atendente|humano)\\b.*")) {
            return Optional.of(chamarAtendente(conversa));
        }
        if (AGENDAR.contains(texto)) {
            return Optional.of(Passo.irPara(EstadoConversa.ESCOLHENDO_SERVICO, ContextoConversa.VAZIO));
        }
        if (MEUS_HORARIOS.contains(texto)) {
            return Optional.of(listarHorarios(a));
        }
        return MENU.contains(texto)
                ? Optional.of(Passo.irPara(EstadoConversa.INICIO, ContextoConversa.VAZIO)) : Optional.empty();
    }

    private Optional<Passo> tratarBotao(Atendimento a, Conversa conversa, MensagemRecebida m) {
        int separador = m.acao().indexOf(':');
        if (separador < 0) {
            return Optional.empty();
        }
        String valor = m.acao().substring(separador + 1);
        return Optional.ofNullable(switch (m.acao().substring(0, separador)) {
            case Acoes.MENU -> menu(a, conversa, valor);
            case Acoes.VER_AGENDAMENTO -> detalhar(a, meu(a, valor));
            case Acoes.CONFIRMAR -> confirmar(a, conversa, meu(a, valor));
            case Acoes.CANCELAR -> cancelar(a, conversa, meu(a, valor));
            case Acoes.REMARCAR -> remarcar(meu(a, valor));
            case Acoes.CONSENTIMENTO -> consentir(a, conversa, "sim".equals(valor));
            default -> null;
        });
    }

    private Passo menu(Atendimento a, Conversa conversa, String valor) {
        return switch (valor) {
            case "agendar" -> Passo.irPara(EstadoConversa.ESCOLHENDO_SERVICO, ContextoConversa.VAZIO);
            case "meus" -> listarHorarios(a);
            case "atendente" -> chamarAtendente(conversa);
            default -> Passo.irPara(EstadoConversa.INICIO, ContextoConversa.VAZIO);
        };
    }

    private Passo chamarAtendente(Conversa conversa) {
        conversa.pausar();
        eventos.publishEvent(new AtendentePedido(TenantContext.atual(), conversa.getCliente().getNome()));
        return manterEtapa(conversa, new Texto("Certo! Alguém da barbearia vai responder por aqui assim que puder. "
                + "Para voltar ao atendimento automático, envie *menu*."));
    }

    private Passo listarHorarios(Atendimento a) {
        var horarios = consulta.futurosDoCliente(a.cliente().getId());
        if (horarios.isEmpty()) {
            return Passo.menu("Você não tem horário marcado. Quer agendar?");
        }
        var opcoes = horarios.stream().limit(Lista.MAXIMO)
                .map(h -> new Opcao(Acoes.VER_AGENDAMENTO + ":" + h.id(), Formatos.diaEHora(h.inicio(), a.fuso()),
                        h.servico() + " com " + h.profissional()))
                .toList();
        return Passo.responder(EstadoConversa.INICIO, ContextoConversa.VAZIO,
                new Lista("Estes são os seus horários. Toque em um para remarcar ou cancelar.", "Ver horários", opcoes));
    }

    private Passo detalhar(Atendimento a, AgendamentoView h) {
        if (!h.pendente()) {
            return Passo.menu("Esse horário não está mais ativo.");
        }
        return Passo.responder(EstadoConversa.INICIO, ContextoConversa.VAZIO, new Botoes(
                "*" + h.servico() + "* com " + h.profissional() + "\n" + Formatos.diaEHora(h.inicio(), a.fuso()),
                Acoes.com(Acoes.REMARCAR, h.id(), "Remarcar"), Acoes.com(Acoes.CANCELAR, h.id(), "Cancelar"),
                Acoes.VOLTAR));
    }

    private Passo confirmar(Atendimento a, Conversa conversa, AgendamentoView h) {
        agenda.confirmar(h.id(), a.cliente().getId());
        return manterEtapa(conversa, new Texto("Perfeito! Te esperamos "
                + Formatos.quandoRelativo(h.inicio(), clock.instant(), a.fuso()) + "."));
    }

    /** A resposta ao cliente sai pelo evento AgendamentoCancelado. */
    private Passo cancelar(Atendimento a, Conversa conversa, AgendamentoView h) {
        agenda.cancelarPeloCliente(h.id(), a.cliente().getId());
        return manterEtapa(conversa);
    }

    private Passo remarcar(AgendamentoView h) {
        if (!h.pendente()) {
            return Passo.menu("Esse horário não está mais ativo. Quer marcar outro?");
        }
        return Passo.irPara(EstadoConversa.ESCOLHENDO_DIA,
                new ContextoConversa(h.servicoId(), h.profissionalId(), null, h.id()));
    }

    private Passo consentir(Atendimento a, Conversa conversa, boolean aceitou) {
        clientes.registrarConsentimento(a.cliente().getId(), aceitou);
        return manterEtapa(conversa, new Texto(aceitou
                ? "Combinado! Se quiser parar de receber, é só enviar *PARAR*."
                : "Pronto, você não vai mais receber nossos convites. Os lembretes dos horários que você marcar continuam."));
    }

    /** Ação lateral, que não interrompe uma escolha em andamento. */
    private static Passo manterEtapa(Conversa c, MensagemSaida... mensagens) {
        return Passo.responder(c.getEstadoAtual(), c.getContexto(), mensagens);
    }

    private AgendamentoView meu(Atendimento a, String id) {
        return (id.matches("\\d{1,18}") ? consulta.buscar(Long.parseLong(id)) : Optional.<AgendamentoView>empty())
                .filter(h -> h.clienteId() == a.cliente().getId())
                .orElseThrow(() -> new NaoEncontradoException("Não encontrei esse horário."));
    }
}
