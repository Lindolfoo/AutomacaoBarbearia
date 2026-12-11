package com.henrique.barbearia.painel;

import com.henrique.barbearia.agenda.AgendamentoView;
import com.henrique.barbearia.agenda.CatalogoService;
import com.henrique.barbearia.agenda.ConsultaAgendaService;
import com.henrique.barbearia.agenda.DisponibilidadeService;
import com.henrique.barbearia.agenda.DisponibilidadeService.PeriodoLivre;
import com.henrique.barbearia.agenda.StatusAgendamento;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequiredArgsConstructor
class HojeController {

    record ResumoDoDia(long agendados, long confirmados, BigDecimal previsto) {

        static ResumoDoDia de(List<AgendamentoView> agendamentos) {
            return new ResumoDoDia(agendamentos.size(),
                    agendamentos.stream().filter(AgendamentoView::confirmado).count(),
                    agendamentos.stream().filter(a -> a.status() != StatusAgendamento.FALTOU)
                            .map(AgendamentoView::preco).reduce(BigDecimal.ZERO, BigDecimal::add));
        }
    }

    /** Linha da lista "Próximos": um atendimento ou um período livre, nunca os dois. */
    record Linha(Instant inicio, AgendamentoView agendamento, PeriodoLivre livre) {
    }

    private final ConsultaAgendaService consulta;
    private final DisponibilidadeService disponibilidade;
    private final CatalogoService catalogo;
    private final Clock clock;

    /** @param profissional nulo = todos */
    @GetMapping("/painel")
    String hoje(@RequestParam(required = false) Long profissional, Model model) {
        var hoje = consulta.hoje();
        var agora = clock.instant();
        var doDia = consulta.agendamentos(hoje, hoje.plusDays(1));
        var visiveis = doDia.stream()
                .filter(a -> profissional == null || a.profissionalId() == profissional).toList();
        var pendentes = visiveis.stream().filter(AgendamentoView::pendente).toList();
        var livres = disponibilidade.periodosLivres(hoje).stream()
                .filter(l -> profissional == null || l.profissionalId() == profissional);

        model.addAttribute("hoje", hoje);
        model.addAttribute("profissionais", catalogo.profissionaisAtivos());
        model.addAttribute("escolhido", profissional);
        model.addAttribute("resumo", ResumoDoDia.de(doDia));
        model.addAttribute("atuais", pendentes.stream()
                .filter(a -> !a.inicio().isAfter(agora) && a.fim().isAfter(agora)).toList());
        model.addAttribute("semBaixa", pendentes.stream().filter(a -> !a.fim().isAfter(agora)).toList());
        model.addAttribute("proximos", Stream.concat(
                        pendentes.stream().filter(a -> a.inicio().isAfter(agora)).map(a -> new Linha(a.inicio(), a, null)),
                        livres.map(l -> new Linha(l.inicio(), null, l)))
                .sorted(Comparator.comparing(Linha::inicio)).toList());
        model.addAttribute("encerrados", visiveis.stream().filter(a -> !a.pendente()).toList());
        return "painel/hoje";
    }
}
