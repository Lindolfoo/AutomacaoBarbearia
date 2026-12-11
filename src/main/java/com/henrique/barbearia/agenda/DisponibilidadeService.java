package com.henrique.barbearia.agenda;

import com.henrique.barbearia.core.barbearia.Barbearia;
import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.barbearia.HorarioFuncionamento;
import com.henrique.barbearia.shared.NaoEncontradoException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Busca expediente, agendamentos e bloqueios no banco e entrega à {@link CalculadoraDisponibilidade}. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, noRollbackFor = NaoEncontradoException.class)
public class DisponibilidadeService {

    public static final int DIAS_A_FRENTE = 30;

    /**
     * O que o cliente quer marcar.
     *
     * @param profissionalId nulo = qualquer um
     * @param remarcandoId   agendamento que será movido: o horário atual dele conta como livre
     */
    public record Pedido(long servicoId, Long profissionalId, Long remarcandoId) {
    }

    /** Período vago na agenda de um profissional. */
    public record PeriodoLivre(long profissionalId, String profissional, Instant inicio, Instant fim) {
    }

    private static final int MINUTOS_DE_ARREDONDAMENTO = 5;

    private final BarbeariaService barbearias;
    private final ServicoRepository servicos;
    private final ProfissionalRepository profissionais;
    private final AgendamentoRepository agendamentos;
    private final BloqueioAgendaRepository bloqueios;
    private final Clock clock;

    /** Próximos dias com pelo menos um horário livre. */
    public List<LocalDate> diasComHorario(Pedido pedido) {
        var hoje = LocalDate.now(clock.withZone(barbearias.atual().fuso()));
        return List.copyOf(livresPorDia(pedido, hoje, hoje.plusDays(DIAS_A_FRENTE)).keySet());
    }

    public List<Instant> horariosDoDia(Pedido pedido, LocalDate dia) {
        return livresPorDia(pedido, dia, dia.plusDays(1)).getOrDefault(dia, List.of());
    }

    /** Vagas de hoje em diante, em ordem de horário, em que cabe pelo menos o serviço mais curto. */
    public List<PeriodoLivre> periodosLivres(LocalDate dia) {
        var minimo = servicos.findByAtivoTrueOrderById().stream().map(Servico::duracao).min(Comparator.naturalOrder());
        if (minimo.isEmpty()) {
            return List.of();
        }
        var barbearia = barbearias.atual();
        var turnos = turnos(barbearia, dia, dia.plusDays(1));
        var ocupados = ocupados(barbearia.fuso(), null, dia, dia.plusDays(1));
        return profissionais.findByAtivoTrueOrderById().stream()
                .flatMap(p -> CalculadoraDisponibilidade.periodosLivres(turnos, minimo.get(),
                                ocupados.getOrDefault(p.getId(), List.of()), proximoHorarioRedondo()).stream()
                        .map(i -> new PeriodoLivre(p.getId(), p.getNome(), i.inicio(), i.fim())))
                .sorted(Comparator.comparing(PeriodoLivre::inicio))
                .toList();
    }

    /** 14:07 vira 14:10. */
    private Instant proximoHorarioRedondo() {
        long passo = Duration.ofMinutes(MINUTOS_DE_ARREDONDAMENTO).toSeconds();
        return Instant.ofEpochSecond(Math.ceilDiv(clock.instant().getEpochSecond(), passo) * passo);
    }

    private Map<LocalDate, List<Instant>> livresPorDia(Pedido pedido, LocalDate de, LocalDate ate) {
        var duracao = duracao(pedido);
        var candidatos = profissionais.findByAtivoTrueOrderById().stream()
                .filter(p -> pedido.profissionalId() == null || p.getId().equals(pedido.profissionalId()))
                .toList();
        var porProfissional = livres(candidatos, duracao, pedido.remarcandoId(), de, ate);
        var fuso = barbearias.atual().fuso();

        var porDia = new TreeMap<LocalDate, TreeSet<Instant>>();
        porProfissional.values().stream().flatMap(Collection::stream)
                .forEach(i -> porDia.computeIfAbsent(i.atZone(fuso).toLocalDate(), d -> new TreeSet<>()).add(i));
        var resultado = new TreeMap<LocalDate, List<Instant>>();
        porDia.forEach((dia, horarios) -> resultado.put(dia, List.copyOf(horarios)));
        return resultado;
    }

    /** Na remarcação vale a duração já combinada, mesmo que o serviço tenha mudado depois. */
    Duration duracao(Pedido pedido) {
        if (pedido.remarcandoId() != null) {
            return agendamentos.findById(pedido.remarcandoId())
                    .orElseThrow(() -> new NaoEncontradoException("Agendamento não encontrado.")).duracao();
        }
        return servicos.findById(pedido.servicoId())
                .orElseThrow(() -> new NaoEncontradoException("Serviço não encontrado.")).duracao();
    }

    /** Inícios livres de cada profissional entre {@code de} (inclusive) e {@code ate} (exclusive). */
    Map<Long, List<Instant>> livres(List<Profissional> candidatos, Duration duracao, Long ignorarAgendamentoId,
                                    LocalDate de, LocalDate ate) {
        var barbearia = barbearias.atual();
        var turnos = turnos(barbearia, de, ate);
        var ocupados = ocupados(barbearia.fuso(), ignorarAgendamentoId, de, ate);
        var livres = new HashMap<Long, List<Instant>>();
        for (var profissional : candidatos) {
            livres.put(profissional.getId(), CalculadoraDisponibilidade.horariosLivres(turnos, duracao,
                    barbearia.passoAgenda(), ocupados.getOrDefault(profissional.getId(), List.of()), clock.instant()));
        }
        return livres;
    }

    private Map<Long, List<Intervalo>> ocupados(ZoneId fuso, Long ignorarId, LocalDate de, LocalDate ate) {
        var inicio = de.atStartOfDay(fuso).toInstant();
        var fim = ate.atStartOfDay(fuso).toInstant();
        var ocupados = new HashMap<Long, List<Intervalo>>();
        for (var a : agendamentos.ocupacoes(inicio, fim)) {
            if (ignorarId == null || a.agendamentoId() != ignorarId) {
                ocupados.computeIfAbsent(a.profissionalId(), id -> new ArrayList<>())
                        .add(new Intervalo(a.inicio(), a.fim()));
            }
        }
        for (var b : bloqueios.noPeriodo(inicio, fim)) {
            ocupados.computeIfAbsent(b.getProfissional().getId(), id -> new ArrayList<>())
                    .add(new Intervalo(b.getInicio(), b.getFim()));
        }
        return ocupados;
    }

    private List<Intervalo> turnos(Barbearia barbearia, LocalDate de, LocalDate ate) {
        var funcionamento = barbearias.funcionamento();
        var turnos = new ArrayList<Intervalo>();
        de.datesUntil(ate).forEach(dia -> {
            var horario = funcionamento.get(dia.getDayOfWeek());
            if (horario != null) {
                turnos.addAll(turnosDoDia(horario, dia, barbearia.fuso()));
            }
        });
        return turnos;
    }

    private static List<Intervalo> turnosDoDia(HorarioFuncionamento h, LocalDate dia, ZoneId fuso) {
        if (h.getIntervaloInicio() == null) {
            return List.of(turno(dia, h.getAbre(), h.getFecha(), fuso));
        }
        return List.of(turno(dia, h.getAbre(), h.getIntervaloInicio(), fuso),
                turno(dia, h.getIntervaloFim(), h.getFecha(), fuso));
    }

    private static Intervalo turno(LocalDate dia, LocalTime de, LocalTime ate, ZoneId fuso) {
        return new Intervalo(dia.atTime(de).atZone(fuso).toInstant(), dia.atTime(ate).atZone(fuso).toInstant());
    }
}
