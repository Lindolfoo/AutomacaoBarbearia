package com.henrique.barbearia.agenda;

import com.henrique.barbearia.core.barbearia.BarbeariaService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Leituras para o painel, a API e a conversa. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ConsultaAgendaService {

    /** @param geral feito para todos de uma vez; só o dono remove */
    public record BloqueioView(long id, long profissionalId, String profissional, Instant inicio, Instant fim, String motivo,
                               boolean geral) {
    }

    /**
     * @param faturamento soma dos concluídos
     * @param previsto    soma do que ainda está agendado ou confirmado
     * @param recuperados horários que o próprio cliente cancelou ou remarcou nesta semana, antes da hora
     */
    public record RelatorioSemanal(LocalDate inicio, LocalDate fim, long concluidos, long faltas, long cancelados,
                                   long pendentes, BigDecimal faturamento, BigDecimal previsto,
                                   Map<LocalDate, Long> concluidosPorDia, long lembretes, long recuperados) {

        /** Percentual de faltas entre os atendimentos já encerrados. */
        public long percentualDeFaltas() {
            long encerrados = concluidos + faltas;
            return encerrados == 0 ? 0 : Math.round(100.0 * faltas / encerrados);
        }
    }

    /**
     * @param proximo   o que está acontecendo ou o próximo marcado; nulo se não houver
     * @param historico do mais novo para o mais antigo, sem os cancelados
     */
    public record VisitasDoCliente(long visitas, long faltas, AgendamentoView proximo, List<AgendamentoView> historico) {
    }

    private static final int MAXIMO_NO_HISTORICO = 30;

    private final AgendamentoRepository agendamentos;
    private final EventoAgendaRepository eventos;
    private final BloqueioAgendaRepository bloqueios;
    private final BarbeariaService barbearias;
    private final Clock clock;

    public LocalDate hoje() {
        return LocalDate.now(clock.withZone(barbearias.atual().fuso()));
    }

    /** @param ate exclusive */
    public List<AgendamentoView> agendamentos(LocalDate de, LocalDate ate) {
        return agendamentos.ativosNoPeriodo(inicioDo(de), inicioDo(ate)).stream().map(AgendamentoView::de).toList();
    }

    /** @param ate exclusive */
    public List<BloqueioView> bloqueios(LocalDate de, LocalDate ate) {
        return bloqueios.noPeriodo(inicioDo(de), inicioDo(ate)).stream()
                .map(ConsultaAgendaService::view).toList();
    }

    public Optional<BloqueioView> buscarBloqueio(long id) {
        return bloqueios.findById(id).map(ConsultaAgendaService::view);
    }

    private static BloqueioView view(BloqueioAgenda b) {
        return new BloqueioView(b.getId(), b.getProfissional().getId(), b.getProfissional().getNome(),
                b.getInicio(), b.getFim(), b.getMotivo(), b.isGeral());
    }

    public VisitasDoCliente visitasDoCliente(long clienteId) {
        var agora = clock.instant();
        var todos = agendamentos.doCliente(clienteId, Limit.of(MAXIMO_NO_HISTORICO)).stream().map(AgendamentoView::de).toList();
        var emAberto = todos.stream().filter(a -> a.pendente() && a.fim().isAfter(agora)).toList();
        return new VisitasDoCliente(
                agendamentos.countByClienteIdAndStatus(clienteId, StatusAgendamento.CONCLUIDO),
                agendamentos.countByClienteIdAndStatus(clienteId, StatusAgendamento.FALTOU),
                emAberto.isEmpty() ? null : emAberto.getLast(),
                todos.stream().filter(a -> !emAberto.contains(a)).toList());
    }

    public List<AgendamentoView> futurosDoCliente(long clienteId) {
        return agendamentos.futurosDoCliente(clienteId, clock.instant(), StatusAgendamento.PENDENTES)
                .stream().map(AgendamentoView::de).toList();
    }

    public Optional<AgendamentoView> buscar(long id) {
        return agendamentos.buscarCompleto(id).map(AgendamentoView::de);
    }

    public RelatorioSemanal relatorioDaSemana(LocalDate diaDaSemana) {
        var inicio = segundaFeiraDe(diaDaSemana);
        var fim = inicio.plusDays(7);
        var de = inicioDo(inicio);
        var ate = inicioDo(fim);
        var fuso = barbearias.atual().fuso();
        Map<StatusAgendamento, AgendamentoRepository.TotalPorStatus> totais =
                agendamentos.totais(de, ate).stream()
                        .collect(Collectors.toMap(AgendamentoRepository.TotalPorStatus::status, Function.identity()));
        return new RelatorioSemanal(inicio, fim.minusDays(1),
                quantidade(totais, StatusAgendamento.CONCLUIDO),
                quantidade(totais, StatusAgendamento.FALTOU),
                quantidade(totais, StatusAgendamento.CANCELADO),
                quantidade(totais, StatusAgendamento.AGENDADO) + quantidade(totais, StatusAgendamento.CONFIRMADO),
                valor(totais, StatusAgendamento.CONCLUIDO),
                valor(totais, StatusAgendamento.AGENDADO).add(valor(totais, StatusAgendamento.CONFIRMADO)),
                agendamentos.inicioDosConcluidos(de, ate).stream()
                        .collect(Collectors.groupingBy(i -> i.atZone(fuso).toLocalDate(), Collectors.counting())),
                eventos.contar(Set.of(EventoAgenda.Tipo.LEMBRETE_ENVIADO), de, ate),
                eventos.contar(Set.of(EventoAgenda.Tipo.CANCELADO_PELO_CLIENTE, EventoAgenda.Tipo.REMARCADO), de, ate));
    }

    public static LocalDate segundaFeiraDe(LocalDate dia) {
        return dia.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private Instant inicioDo(LocalDate dia) {
        return dia.atStartOfDay(barbearias.atual().fuso()).toInstant();
    }

    private static long quantidade(Map<StatusAgendamento, AgendamentoRepository.TotalPorStatus> t, StatusAgendamento s) {
        return t.containsKey(s) ? t.get(s).quantidade() : 0;
    }

    private static BigDecimal valor(Map<StatusAgendamento, AgendamentoRepository.TotalPorStatus> t, StatusAgendamento s) {
        return t.containsKey(s) ? t.get(s).valor() : BigDecimal.ZERO;
    }
}
