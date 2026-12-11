package com.henrique.barbearia.painel;

import com.henrique.barbearia.agenda.AgendaService;
import com.henrique.barbearia.agenda.AgendamentoView;
import com.henrique.barbearia.agenda.CatalogoService;
import com.henrique.barbearia.agenda.ConsultaAgendaService;
import com.henrique.barbearia.agenda.DisponibilidadeService;
import com.henrique.barbearia.agenda.ExpedienteService;
import com.henrique.barbearia.agenda.StatusAgendamento;
import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.barbearia.Expediente;
import com.henrique.barbearia.mensageria.conversa.ConversaService;
import com.henrique.barbearia.shared.Formatos;
import com.henrique.barbearia.shared.NaoEncontradoException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/painel")
@RequiredArgsConstructor
class AgendaController {

    private final AgendaService agenda;
    private final ConsultaAgendaService consulta;
    private final DisponibilidadeService disponibilidade;
    private final ExpedienteService expedientes;
    private final CatalogoService catalogo;
    private final BarbeariaService barbearias;
    private final ConversaService conversas;
    private final Clock clock;

    @GetMapping("/agenda")
    String dia(@RequestParam(required = false) LocalDate dia, Model model) {
        var hoje = consulta.hoje();
        var escolhido = dia == null ? hoje : dia;
        var segunda = ConsultaAgendaService.segundaFeiraDe(escolhido);
        var funcionamento = barbearias.expedientes();
        boolean mostraDomingo = funcionamento.containsKey(DayOfWeek.SUNDAY) || escolhido.getDayOfWeek() == DayOfWeek.SUNDAY;
        var expediente = funcionamento.get(escolhido.getDayOfWeek());
        var agendamentos = consulta.agendamentos(escolhido, escolhido.plusDays(1));
        var profissionais = catalogo.profissionaisAtivos();
        var trabalham = new HashMap<Long, Expediente>();
        expedientes.semanas(profissionais).forEach((id, semana) -> trabalham.put(id, semana.get(escolhido.getDayOfWeek())));

        model.addAttribute("hoje", hoje);
        model.addAttribute("dia", escolhido);
        model.addAttribute("dias", segunda.datesUntil(segunda.plusDays(mostraDomingo ? 7 : 6)).toList());
        model.addAttribute("fechado", expediente == null && agendamentos.isEmpty());
        model.addAttribute("grade", GradeDoDia.montar(escolhido, barbearias.atual().fuso(), clock.instant(),
                new GradeDoDia.Conteudo(expediente, trabalham, profissionais, agendamentos,
                        consulta.bloqueios(escolhido, escolhido.plusDays(1)), disponibilidade.periodosLivres(escolhido))));
        return "painel/agenda";
    }

    @GetMapping("/agendamentos/{id}")
    String agendamento(@PathVariable long id, Model model) {
        var agendamento = consulta.buscar(id)
                .orElseThrow(() -> new NaoEncontradoException("Agendamento não encontrado."));
        model.addAttribute("a", agendamento);
        model.addAttribute("comecou", !agendamento.inicio().isAfter(clock.instant()));
        model.addAttribute("hoje", consulta.hoje());
        model.addAttribute("dia", agendamento.inicio().atZone(barbearias.atual().fuso()).toLocalDate());
        model.addAttribute("conversaId", conversas.idDoCliente(agendamento.clienteId()).orElse(null));
        return "painel/agendamento";
    }

    @PostMapping("/agendamentos/{id}/concluir")
    String concluir(@PathVariable long id, HttpServletRequest requisicao) {
        agenda.encerrar(id, StatusAgendamento.CONCLUIDO);
        return Origem.redirecionar(requisicao);
    }

    @PostMapping("/agendamentos/{id}/falta")
    String falta(@PathVariable long id, HttpServletRequest requisicao) {
        agenda.encerrar(id, StatusAgendamento.FALTOU);
        return Origem.redirecionar(requisicao);
    }

    @PostMapping("/agendamentos/{id}/cancelar")
    String cancelar(@PathVariable long id, HttpServletRequest requisicao) {
        agenda.cancelarPelaBarbearia(id);
        return Origem.redirecionar(requisicao);
    }

    @GetMapping("/agendamentos/{id}/remarcar")
    String escolherNovoHorario(@PathVariable long id, Model model) {
        var agendamento = consulta.buscar(id).filter(AgendamentoView::pendente)
                .orElseThrow(() -> new NaoEncontradoException("Este horário não está mais ativo."));
        var inicio = agendamento.inicio().atZone(barbearias.atual().fuso());
        model.addAttribute("a", agendamento);
        model.addAttribute("dia", inicio.toLocalDate());
        model.addAttribute("hora", inicio.toLocalTime());
        model.addAttribute("hoje", consulta.hoje());
        model.addAttribute("profissionais", catalogo.profissionaisAtivos());
        return "painel/remarcar";
    }

    @PostMapping("/agendamentos/{id}/remarcar")
    String remarcar(@PathVariable long id, @RequestParam long profissionalId, @RequestParam LocalDate dia,
                    @RequestParam LocalTime hora, RedirectAttributes avisos) {
        var fuso = barbearias.atual().fuso();
        var novo = agenda.remarcarPelaBarbearia(id, profissionalId, dia.atTime(hora).atZone(fuso).toInstant());
        avisos.addFlashAttribute("sucesso", "Horário alterado para " + Formatos.diaEHora(novo.inicio(), fuso)
                + ", com " + novo.profissional() + ".");
        return "redirect:/painel/agendamentos/" + id;
    }

    @GetMapping("/bloqueios/novo")
    String novoBloqueio(@RequestParam(required = false) LocalDate dia, Model model) {
        model.addAttribute("dia", dia == null ? consulta.hoje() : dia);
        model.addAttribute("profissionais", catalogo.profissionaisAtivos());
        return "painel/bloquear";
    }

    @GetMapping("/bloqueios/{id}")
    String bloqueio(@PathVariable long id, Model model) {
        var bloqueio = consulta.buscarBloqueio(id)
                .orElseThrow(() -> new NaoEncontradoException("Bloqueio não encontrado."));
        model.addAttribute("b", bloqueio);
        model.addAttribute("dia", bloqueio.inicio().atZone(barbearias.atual().fuso()).toLocalDate());
        return "painel/bloqueio";
    }

    @PostMapping("/bloqueios")
    String bloquear(@RequestParam(required = false) Long profissionalId, @RequestParam LocalDateTime inicio,
                    @RequestParam LocalDateTime fim, @RequestParam(required = false) String motivo,
                    RedirectAttributes avisos) {
        var fuso = barbearias.atual().fuso();
        agenda.bloquear(profissionalId, inicio.atZone(fuso).toInstant(), fim.atZone(fuso).toInstant(), motivo);
        avisos.addFlashAttribute("sucesso", "Horário bloqueado.");
        return "redirect:/painel/agenda?dia=" + inicio.toLocalDate();
    }

    @PostMapping("/bloqueios/{id}/remover")
    String desbloquear(@PathVariable long id, @RequestParam LocalDate dia, RedirectAttributes avisos) {
        agenda.desbloquear(id);
        avisos.addFlashAttribute("sucesso", "Horário liberado.");
        return "redirect:/painel/agenda?dia=" + dia;
    }
}
