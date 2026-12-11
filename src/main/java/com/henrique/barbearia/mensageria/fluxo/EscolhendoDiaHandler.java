package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.agenda.CatalogoService;
import com.henrique.barbearia.agenda.DisponibilidadeService;
import com.henrique.barbearia.agenda.DisponibilidadeService.Pedido;
import com.henrique.barbearia.mensageria.conversa.ContextoConversa;
import com.henrique.barbearia.mensageria.conversa.EstadoConversa;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Lista;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Opcao;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Texto;
import com.henrique.barbearia.shared.Formatos;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
class EscolhendoDiaHandler extends EtapaDeLista {

    private final DisponibilidadeService disponibilidade;
    private final CatalogoService catalogo;
    private final Clock clock;

    EscolhendoDiaHandler(DisponibilidadeService disponibilidade, CatalogoService catalogo, Clock clock) {
        super(EstadoConversa.ESCOLHENDO_DIA, Acoes.DIA);
        this.disponibilidade = disponibilidade;
        this.catalogo = catalogo;
        this.clock = clock;
    }

    @Override
    Lista lista(ContextoConversa contexto, List<Opcao> pagina) {
        return new Lista(contexto.remarcandoId() == null ? "Para qual dia?" : "Para qual dia você quer mudar?",
                "Ver dias", pagina);
    }

    @Override
    List<Opcao> opcoes(Atendimento a, ContextoConversa contexto) {
        var hoje = LocalDate.now(clock.withZone(a.fuso()));
        return disponibilidade.diasComHorario(pedido(contexto)).stream()
                .map(dia -> new Opcao(Acoes.DIA + ":" + dia, Formatos.dia(dia), apelido(dia, hoje)))
                .toList();
    }

    @Override
    Passo semOpcoes(Atendimento a, ContextoConversa contexto) {
        boolean haOutroProfissional = contexto.profissionalId() != null && catalogo.profissionaisQueFazem(contexto.servicoId())
                .stream().anyMatch(p -> !p.getId().equals(contexto.profissionalId()));
        if (haOutroProfissional) {
            return Passo.irPara(EstadoConversa.ESCOLHENDO_PROFISSIONAL, contexto.comProfissional(null),
                    new Texto("Esse profissional não tem horário livre nos próximos " + DisponibilidadeService.DIAS_A_FRENTE
                            + " dias."));
        }
        return Passo.menu("Não há horários livres nos próximos " + DisponibilidadeService.DIAS_A_FRENTE
                + " dias. Quer tentar outra opção?");
    }

    @Override
    Passo escolher(Atendimento a, ContextoConversa contexto, String valor) {
        try {
            return Passo.irPara(EstadoConversa.ESCOLHENDO_HORARIO, contexto.comDia(LocalDate.parse(valor)));
        } catch (DateTimeParseException e) {
            return Passo.irPara(EstadoConversa.ESCOLHENDO_DIA, contexto);
        }
    }

    static Pedido pedido(ContextoConversa c) {
        return new Pedido(c.servicoId(), c.profissionalId(), c.remarcandoId());
    }

    private static String apelido(LocalDate dia, LocalDate hoje) {
        if (dia.equals(hoje)) {
            return "Hoje";
        }
        return dia.equals(hoje.plusDays(1)) ? "Amanhã" : null;
    }
}
