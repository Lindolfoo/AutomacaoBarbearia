package com.henrique.barbearia.painel;

import com.henrique.barbearia.agenda.ConsultaAgendaService;
import com.henrique.barbearia.agenda.ConsultaAgendaService.RelatorioSemanal;
import com.henrique.barbearia.agendador.ReativacaoService;
import com.henrique.barbearia.core.barbearia.BarbeariaService;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequiredArgsConstructor
class ResumoController {

    /** @param altura porcentagem em relação ao maior dia */
    record Barra(LocalDate dia, long atendimentos, long altura, boolean maior) {
    }

    private final ConsultaAgendaService consulta;
    private final ReativacaoService reativacao;
    private final BarbeariaService barbearias;

    @GetMapping("/painel/resumo")
    String semana(@RequestParam(required = false) LocalDate dia, Model model) {
        var hoje = consulta.hoje();
        var relatorio = consulta.relatorioDaSemana(dia == null ? hoje : dia);
        var barras = barras(relatorio);
        model.addAttribute("r", relatorio);
        model.addAttribute("barras", barras);
        model.addAttribute("ultimoDia", barras.getLast().dia());
        model.addAttribute("semanaAtual", !hoje.isBefore(relatorio.inicio()) && !hoje.isAfter(relatorio.fim()));
        model.addAttribute("sumidos", reativacao.sumidos());
        return "painel/resumo";
    }

    /** Domingo só aparece se a barbearia abre ou atendeu nesse dia. */
    private List<Barra> barras(RelatorioSemanal r) {
        var porDia = r.concluidosPorDia();
        long maior = porDia.values().stream().mapToLong(Long::longValue).max().orElse(0);
        boolean domingo = porDia.containsKey(r.fim()) || barbearias.funcionamento().containsKey(DayOfWeek.SUNDAY);
        return r.inicio().datesUntil(domingo ? r.fim().plusDays(1) : r.fim()).map(d -> {
            long total = porDia.getOrDefault(d, 0L);
            return new Barra(d, total, maior == 0 ? 0 : 100 * total / maior, maior > 0 && total == maior);
        }).toList();
    }
}
