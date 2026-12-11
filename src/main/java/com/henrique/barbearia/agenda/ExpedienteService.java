package com.henrique.barbearia.agenda;

import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.barbearia.BarbeariaService.DiaDeFuncionamento;
import com.henrique.barbearia.core.barbearia.Expediente;
import com.henrique.barbearia.shared.NaoEncontradoException;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Quando cada profissional trabalha: o horário da barbearia ou um próprio, sempre com as portas abertas. */
@Service
@RequiredArgsConstructor
@Transactional
public class ExpedienteService {

    private final BarbeariaService barbearias;
    private final ProfissionalRepository profissionais;
    private final HorarioProfissionalRepository horarios;
    private final AgendamentoRepository agendamentos;
    private final Clock clock;

    /** Semana de trabalho de cada um. Dia ausente = folga ou barbearia fechada. */
    @Transactional(readOnly = true)
    public Map<Long, Map<DayOfWeek, Expediente>> semanas(Collection<Profissional> dos) {
        var barbearia = barbearias.expedientes();
        var proprios = new HashMap<Long, Map<DayOfWeek, Expediente>>();
        for (var h : horarios.findAll()) {
            var portas = barbearia.get(h.getDiaSemana());
            if (portas != null) {
                h.expediente().dentroDe(portas).ifPresent(e -> proprios
                        .computeIfAbsent(h.getProfissionalId(), id -> new EnumMap<>(DayOfWeek.class)).put(h.getDiaSemana(), e));
            }
        }
        var semanas = new HashMap<Long, Map<DayOfWeek, Expediente>>();
        dos.forEach(p -> semanas.put(p.getId(),
                p.isHorarioProprio() ? proprios.getOrDefault(p.getId(), Map.of()) : barbearia));
        return semanas;
    }

    /** Como o dono preencheu, sem o limite da barbearia. Quem nunca teve horário próprio começa com o dela. */
    @Transactional(readOnly = true)
    public Map<DayOfWeek, Expediente> paraEditar(long profissionalId) {
        var proprios = new EnumMap<DayOfWeek, Expediente>(DayOfWeek.class);
        horarios.findByProfissionalId(profissionalId).forEach(h -> proprios.put(h.getDiaSemana(), h.expediente()));
        return proprios.isEmpty() ? barbearias.expedientes() : proprios;
    }

    /** @return quantos horários já marcados ficaram fora do novo expediente; eles continuam valendo */
    public long alterar(long profissionalId, boolean proprio, List<DiaDeFuncionamento> dias) {
        var profissional = profissionais.findById(profissionalId)
                .orElseThrow(() -> new NaoEncontradoException("Profissional não encontrado."));
        if (proprio) {
            var novos = dias.stream().filter(DiaDeFuncionamento::aberto)
                    .map(d -> new HorarioProfissional(profissionalId, d.dia(), d.expediente())).toList();
            if (novos.isEmpty()) {
                throw new RegraDeNegocioException("Marque pelo menos um dia de trabalho.");
            }
            horarios.deleteAll(horarios.findByProfissionalId(profissionalId));
            horarios.flush(); // apaga antes de inserir: só pode haver uma linha por dia
            horarios.saveAll(novos);
        }
        profissional.usarHorarioProprio(proprio);
        horarios.flush();
        return foraDoExpediente(profissional);
    }

    private long foraDoExpediente(Profissional profissional) {
        var semana = semanas(List.of(profissional)).get(profissional.getId());
        var fuso = barbearias.atual().fuso();
        return agendamentos.futurosDoProfissional(profissional.getId(), clock.instant()).stream().filter(a -> {
            var dia = a.getInicio().atZone(fuso).toLocalDate();
            return turnos(semana, dia, fuso).stream()
                    .noneMatch(t -> !a.getInicio().isBefore(t.inicio()) && !a.getFim().isAfter(t.fim()));
        }).count();
    }

    /** Períodos de trabalho de um dia: o intervalo separa dois turnos. */
    static List<Intervalo> turnos(Map<DayOfWeek, Expediente> semana, LocalDate dia, ZoneId fuso) {
        var e = semana.get(dia.getDayOfWeek());
        var turnos = new ArrayList<Intervalo>();
        if (e != null && e.intervaloInicio() == null) {
            turnos.add(Intervalo.entre(dia, e.abre(), e.fecha(), fuso));
        } else if (e != null) {
            turnos.add(Intervalo.entre(dia, e.abre(), e.intervaloInicio(), fuso));
            turnos.add(Intervalo.entre(dia, e.intervaloFim(), e.fecha(), fuso));
        }
        return turnos;
    }
}
