package com.henrique.barbearia.agenda;

import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.barbearia.Expediente;
import com.henrique.barbearia.shared.NaoEncontradoException;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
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
    private final ExpedienteService expedientes;
    private final ServicoRepository servicos;
    private final ServicoRecusadoRepository recusados;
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

    /** Vagas de hoje em diante, em ordem de horário, em que cabe pelo menos o serviço mais curto do profissional. */
    public List<PeriodoLivre> periodosLivres(LocalDate dia) {
        var barbearia = barbearias.atual();
        var ativos = profissionais.findByAtivoTrueOrderById();
        var semanas = expedientes.semanas(ativos);
        var ocupados = ocupados(barbearia.fuso(), null, dia, dia.plusDays(1));
        var minimos = servicoMaisCurto(ativos);
        return ativos.stream().filter(p -> minimos.containsKey(p.getId()))
                .flatMap(p -> CalculadoraDisponibilidade.periodosLivres(
                                turnos(semanas.get(p.getId()), barbearia.fuso(), dia, dia.plusDays(1)), minimos.get(p.getId()),
                                ocupados.getOrDefault(p.getId(), List.of()), proximoHorarioRedondo()).stream()
                        .map(i -> new PeriodoLivre(p.getId(), p.getNome(), i.inicio(), i.fim())))
                .sorted(Comparator.comparing(PeriodoLivre::inicio))
                .toList();
    }

    /** Duração do serviço mais curto de cada um. Quem não faz nenhum serviço ativo fica de fora. */
    private Map<Long, Duration> servicoMaisCurto(List<Profissional> profissionais) {
        var naoFazem = recusados.findAll().stream().collect(Collectors.groupingBy(ServicoRecusado::getProfissionalId,
                Collectors.mapping(ServicoRecusado::getServicoId, Collectors.toSet())));
        var ativos = servicos.findByAtivoTrueOrderById();
        var minimos = new HashMap<Long, Duration>();
        profissionais.forEach(p -> ativos.stream()
                .filter(s -> !naoFazem.getOrDefault(p.getId(), Set.of()).contains(s.getId()))
                .map(Servico::duracao).min(Comparator.naturalOrder())
                .ifPresent(duracao -> minimos.put(p.getId(), duracao)));
        return minimos;
    }

    /** 14:07 vira 14:10. */
    private Instant proximoHorarioRedondo() {
        long passo = Duration.ofMinutes(MINUTOS_DE_ARREDONDAMENTO).toSeconds();
        return Instant.ofEpochSecond(Math.ceilDiv(clock.instant().getEpochSecond(), passo) * passo);
    }

    private Map<LocalDate, List<Instant>> livresPorDia(Pedido pedido, LocalDate de, LocalDate ate) {
        var duracao = duracao(pedido);
        var naoFazem = recusados.profissionaisQueNaoFazem(pedido.servicoId());
        var candidatos = profissionais.findByAtivoTrueOrderById().stream()
                .filter(p -> !naoFazem.contains(p.getId()))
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
        var semanas = expedientes.semanas(candidatos);
        var ocupados = ocupados(barbearia.fuso(), ignorarAgendamentoId, de, ate);
        var livres = new HashMap<Long, List<Instant>>();
        for (var profissional : candidatos) {
            livres.put(profissional.getId(), CalculadoraDisponibilidade.horariosLivres(
                    turnos(semanas.get(profissional.getId()), barbearia.fuso(), de, ate), duracao,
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

    private static List<Intervalo> turnos(Map<DayOfWeek, Expediente> semana, ZoneId fuso, LocalDate de, LocalDate ate) {
        return de.datesUntil(ate).flatMap(dia -> ExpedienteService.turnos(semana, dia, fuso).stream()).toList();
    }
}
