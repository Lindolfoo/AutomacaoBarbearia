package com.henrique.barbearia.api;

import com.henrique.barbearia.agenda.AgendamentoView;
import com.henrique.barbearia.agenda.ConsultaAgendaService;
import com.henrique.barbearia.agenda.DisponibilidadeService;
import com.henrique.barbearia.agenda.DisponibilidadeService.Pedido;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Agenda")
@SecurityRequirement(name = "token")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
class AgendaApiController {

    private final ConsultaAgendaService consulta;
    private final DisponibilidadeService disponibilidade;

    @GetMapping("/agendamentos")
    List<AgendamentoView> agendamentos(@RequestParam LocalDate dia) {
        return consulta.agendamentos(dia, dia.plusDays(1));
    }

    /** Sem {@code profissionalId}, considera qualquer profissional. */
    @GetMapping("/horarios-livres")
    List<Instant> horariosLivres(@RequestParam long servicoId, @RequestParam(required = false) Long profissionalId,
                                 @RequestParam LocalDate dia) {
        return disponibilidade.horariosDoDia(new Pedido(servicoId, profissionalId, null), dia);
    }
}
