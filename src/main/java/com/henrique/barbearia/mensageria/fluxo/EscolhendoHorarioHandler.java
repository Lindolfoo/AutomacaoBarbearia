package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.agenda.AgendaService;
import com.henrique.barbearia.agenda.DisponibilidadeService;
import com.henrique.barbearia.agenda.HorarioIndisponivelException;
import com.henrique.barbearia.mensageria.conversa.ContextoConversa;
import com.henrique.barbearia.mensageria.conversa.EstadoConversa;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Lista;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Opcao;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Texto;
import com.henrique.barbearia.shared.Formatos;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

/** Última etapa: grava o horário. A confirmação é enviada por quem escuta {@code AgendamentoCriado}. */
@Component
class EscolhendoHorarioHandler extends EtapaDeLista {

    private static final String OUTRO_DIA = "outro-dia";

    private final DisponibilidadeService disponibilidade;
    private final AgendaService agenda;

    EscolhendoHorarioHandler(DisponibilidadeService disponibilidade, AgendaService agenda) {
        super(EstadoConversa.ESCOLHENDO_HORARIO, Acoes.HORARIO);
        this.disponibilidade = disponibilidade;
        this.agenda = agenda;
    }

    @Override
    Lista lista(ContextoConversa contexto, List<Opcao> pagina) {
        return new Lista("Horários livres em *" + Formatos.dia(contexto.dia()) + "*:", "Ver horários", pagina);
    }

    @Override
    List<Opcao> opcoes(Atendimento a, ContextoConversa contexto) {
        return disponibilidade.horariosDoDia(EscolhendoDiaHandler.pedido(contexto), contexto.dia()).stream()
                .map(i -> Acoes.com(Acoes.HORARIO, i.getEpochSecond() + "@" + escolhas(contexto), Formatos.hora(i, a.fuso())))
                .toList();
    }

    @Override
    List<Opcao> fixas() {
        return List.of(Acoes.com(Acoes.HORARIO, OUTRO_DIA, "Escolher outro dia"));
    }

    @Override
    Passo semOpcoes(Atendimento a, ContextoConversa contexto) {
        return Passo.irPara(EstadoConversa.ESCOLHENDO_DIA, contexto.comDia(null),
                new Texto("Não há mais horários livres em " + Formatos.dia(contexto.dia()) + "."));
    }

    @Override
    Passo escolher(Atendimento a, ContextoConversa contexto, String valor) {
        if (OUTRO_DIA.equals(valor)) {
            return Passo.irPara(EstadoConversa.ESCOLHENDO_DIA, contexto.comDia(null));
        }
        var partes = valor.split("@", 2);
        if (partes.length < 2 || !partes[1].equals(escolhas(contexto))) {
            // Lista de uma tentativa anterior: marcar por ela poderia trocar o serviço ou o profissional.
            return Passo.irPara(contexto.dia() == null ? EstadoConversa.ESCOLHENDO_DIA : EstadoConversa.ESCOLHENDO_HORARIO,
                    contexto, new Texto("Essa lista era de outra escolha. Veja a atual:"));
        }
        return marcar(a, contexto, partes[0]);
    }

    /** Vai no id de cada horário, para reconhecer a lista que combina com o que está sendo marcado agora. */
    private static String escolhas(ContextoConversa c) {
        return c.servicoId() + "." + c.profissionalId() + "." + c.remarcandoId();
    }

    private Passo marcar(Atendimento a, ContextoConversa anterior, String segundos) {
        var contexto = anterior;
        try {
            var inicio = Instant.ofEpochSecond(Long.parseLong(segundos));
            contexto = anterior.comDia(inicio.atZone(a.fuso()).toLocalDate()); // pode ser a lista de outro dia
            if (contexto.remarcandoId() == null) {
                agenda.agendar(a.cliente().getId(), contexto.servicoId(), contexto.profissionalId(), inicio);
            } else {
                agenda.remarcar(contexto.remarcandoId(), a.cliente().getId(), contexto.profissionalId(), inicio);
            }
            return Passo.responder(EstadoConversa.AGENDADO, ContextoConversa.VAZIO);
        } catch (HorarioIndisponivelException e) {
            return Passo.irPara(EstadoConversa.ESCOLHENDO_HORARIO, contexto,
                    new Texto(e.getMessage() + " Veja os que ainda estão livres."));
        } catch (NumberFormatException | DateTimeException e) {
            return Passo.irPara(EstadoConversa.ESCOLHENDO_DIA, contexto.comDia(null));
        }
    }
}
