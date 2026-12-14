package com.henrique.barbearia.agenda;

import com.henrique.barbearia.agenda.DisponibilidadeService.Pedido;
import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.cliente.ClienteAnonimizado;
import com.henrique.barbearia.core.cliente.ClienteRepository;
import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.shared.NaoEncontradoException;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Marca, remarca, cancela e encerra horários. As regras de negócio são conferidas antes de qualquer gravação,
 * por isso {@code noRollbackFor}: a conversa do WhatsApp pode tratar o erro e continuar na mesma transação.
 */
@Service
@RequiredArgsConstructor
@Transactional(noRollbackFor = {RegraDeNegocioException.class, NaoEncontradoException.class})
public class AgendaService {

    /** Impede que um só número ocupe a agenda inteira, com folga para quem marca para a família. */
    static final int MAXIMO_DE_PENDENTES = 5;

    /** O cliente sentou na cadeira e o dono só marcou alguns minutos depois. */
    static final Duration ATRASO_ACEITO_NO_ENCAIXE = Duration.ofMinutes(15);

    private final AgendamentoRepository agendamentos;
    private final EventoAgendaRepository historico;
    private final BloqueioAgendaRepository bloqueios;
    private final ServicoRepository servicos;
    private final ServicoRecusadoRepository recusados;
    private final ProfissionalRepository profissionais;
    private final ClienteRepository clientes;
    private final DisponibilidadeService disponibilidade;
    private final BarbeariaService barbearias;
    private final ApplicationEventPublisher eventos;
    private final Clock clock;

    /** @param profissionalId nulo = qualquer um; fica com quem tiver menos atendimentos no dia */
    public AgendamentoView agendar(long clienteId, long servicoId, Long profissionalId, Instant inicio) {
        var servico = servicos.findById(servicoId).filter(Servico::isAtivo)
                .orElseThrow(() -> new RegraDeNegocioException("Esse serviço não está mais disponível."));
        var cliente = clientes.findById(clienteId)
                .orElseThrow(() -> new NaoEncontradoException("Cliente não encontrado."));
        var pendentes = agendamentos.futurosDoCliente(clienteId, clock.instant(), StatusAgendamento.PENDENTES);
        if (pendentes.size() >= MAXIMO_DE_PENDENTES) {
            throw new RegraDeNegocioException("Você já tem " + MAXIMO_DE_PENDENTES
                    + " horários marcados. Para marcar mais, fale com um atendente.");
        }
        var profissional = travarProfissionalLivre(new Pedido(servicoId, profissionalId, null), inicio);
        var agendamento = agendamentos.saveAndFlush(
                new Agendamento(cliente, profissional, servico, inicio, clock.instant()));
        registrar(agendamento, EventoAgenda.Tipo.MARCADO_PELO_CLIENTE);
        eventos.publishEvent(new AgendamentoCriado(TenantContext.atual(), agendamento.getId(), false, true));
        return AgendamentoView.de(agendamento);
    }

    /**
     * Horário marcado pela própria barbearia. O dono decide: pode ser fora do expediente e em qualquer minuto,
     * mas nunca em cima de outro atendimento ou de um bloqueio.
     */
    public AgendamentoView encaixar(long clienteId, long servicoId, long profissionalId, Instant inicio) {
        var servico = servicos.findById(servicoId).filter(Servico::isAtivo)
                .orElseThrow(() -> new RegraDeNegocioException("Escolha um serviço ativo."));
        var cliente = clientes.findById(clienteId).filter(c -> !c.isAnonimizado())
                .orElseThrow(() -> new NaoEncontradoException("Cliente não encontrado."));
        exigirQueFaca(profissionalId, servico);
        var profissional = travarParaEncaixe(profissionalId, servico.getNome(), Intervalo.de(inicio, servico.duracao()), null);
        var agendamento = agendamentos.saveAndFlush(
                new Agendamento(cliente, profissional, servico, inicio, clock.instant()));
        eventos.publishEvent(new AgendamentoCriado(TenantContext.atual(), agendamento.getId(), false, false));
        return AgendamentoView.de(agendamento);
    }

    /** Mudança combinada com o dono. Segue a regra do encaixe e vale até para um atendimento atrasado. */
    public AgendamentoView remarcarPelaBarbearia(long agendamentoId, long profissionalId, Instant novoInicio) {
        var agendamento = obter(agendamentoId);
        if (agendamento.getInicio().equals(novoInicio) && agendamento.getProfissional().getId() == profissionalId) {
            throw new RegraDeNegocioException("Escolha outro horário ou outro profissional.");
        }
        if (agendamento.getProfissional().getId() != profissionalId) {
            exigirQueFaca(profissionalId, agendamento.getServico());
        }
        var profissional = travarParaEncaixe(profissionalId, agendamento.getServico().getNome(),
                Intervalo.de(novoInicio, agendamento.duracao()), agendamentoId);
        agendamento.remarcarPelaBarbearia(profissional, novoInicio, clock.instant());
        agendamentos.flush();
        agendamentos.devolverLembrete(agendamentoId, TenantContext.atual());
        eventos.publishEvent(new AgendamentoCriado(TenantContext.atual(), agendamentoId, true, false));
        return AgendamentoView.de(agendamento);
    }

    private void exigirQueFaca(long profissionalId, Servico servico) {
        if (recusados.profissionaisQueNaoFazem(servico.getId()).contains(profissionalId)) {
            throw new RegraDeNegocioException("Esse profissional não faz " + servico.getNome()
                    + ". Escolha outro ou mude em Ajustes, Profissionais.");
        }
    }

    /** @param ignorarId agendamento que está mudando de lugar; nulo se for novo */
    private Profissional travarParaEncaixe(long profissionalId, String servico, Intervalo horario, Long ignorarId) {
        if (horario.inicio().isBefore(clock.instant().minus(ATRASO_ACEITO_NO_ENCAIXE))) {
            throw new RegraDeNegocioException("Esse horário já passou.");
        }
        var profissional = profissionais.travarAtivos(profissionalId).stream().findFirst()
                .orElseThrow(() -> new RegraDeNegocioException("Escolha um profissional ativo."));
        if (ocupado(profissionalId, horario, ignorarId)) {
            throw new RegraDeNegocioException(profissional.getNome() + " já tem compromisso nesse horário. "
                    + servico + " leva " + Duration.between(horario.inicio(), horario.fim()).toMinutes() + " minutos.");
        }
        return profissional;
    }

    private boolean ocupado(long profissionalId, Intervalo horario, Long ignorarId) {
        return agendamentos.ocupacoes(horario.inicio(), horario.fim()).stream()
                        .anyMatch(o -> o.profissionalId() == profissionalId
                                && (ignorarId == null || o.agendamentoId() != ignorarId))
                || bloqueios.noPeriodo(horario.inicio(), horario.fim()).stream()
                        .anyMatch(b -> b.getProfissional().getId() == profissionalId);
    }

    public AgendamentoView remarcar(long agendamentoId, long clienteId, Long profissionalId, Instant novoInicio) {
        var agendamento = doCliente(agendamentoId, clienteId);
        var profissional = travarProfissionalLivre(
                new Pedido(agendamento.getServico().getId(), profissionalId, agendamentoId), novoInicio);
        Long anterior = agendamento.getProfissional().getId();
        agendamento.remarcar(profissional, novoInicio, clock.instant());
        agendamentos.flush();
        // O job pode ter marcado o lembrete do horário antigo depois que este agendamento foi lido.
        agendamentos.devolverLembrete(agendamentoId, TenantContext.atual());
        registrar(agendamento, EventoAgenda.Tipo.REMARCADO, anterior.equals(profissional.getId()) ? null : anterior);
        eventos.publishEvent(new AgendamentoCriado(TenantContext.atual(), agendamentoId, true, true));
        return AgendamentoView.de(agendamento);
    }

    public void confirmar(long agendamentoId, long clienteId) {
        doCliente(agendamentoId, clienteId).confirmar(clock.instant());
    }

    public void cancelarPeloCliente(long agendamentoId, long clienteId) {
        var agendamento = doCliente(agendamentoId, clienteId);
        agendamento.cancelar(clock.instant());
        registrar(agendamento, EventoAgenda.Tipo.CANCELADO_PELO_CLIENTE);
        eventos.publishEvent(new AgendamentoCancelado(TenantContext.atual(), agendamentoId, true));
    }

    public void cancelarPelaBarbearia(long agendamentoId) {
        obter(agendamentoId).cancelar(clock.instant());
        eventos.publishEvent(new AgendamentoCancelado(TenantContext.atual(), agendamentoId, false));
    }

    public void registrarLembreteEnviado(long agendamentoId) {
        registrar(obter(agendamentoId), EventoAgenda.Tipo.LEMBRETE_ENVIADO);
    }

    private void registrar(Agendamento agendamento, EventoAgenda.Tipo tipo) {
        registrar(agendamento, tipo, null);
    }

    private void registrar(Agendamento agendamento, EventoAgenda.Tipo tipo, Long profissionalAnteriorId) {
        historico.save(new EventoAgenda(agendamento, tipo, profissionalAnteriorId, clock.instant()));
    }

    public void encerrar(long agendamentoId, StatusAgendamento resultado) {
        var agendamento = obter(agendamentoId);
        agendamento.encerrar(resultado, clock.instant());
        agendamentos.flush();
        var cliente = agendamento.getCliente();
        cliente.registrarUltimaVisita(agendamentos.ultimaVisita(cliente.getId()));
    }

    /** @param profissionalId nulo = todos os profissionais ativos (feriado, por exemplo) */
    public void bloquear(Long profissionalId, Instant inicio, Instant fim, String motivo) {
        if (!inicio.isBefore(fim)) {
            throw new RegraDeNegocioException("O início do bloqueio deve ser antes do fim.");
        }
        var periodo = new Intervalo(inicio, fim);
        var travados = profissionais.travarAtivos(profissionalId);
        if (travados.isEmpty()) {
            throw new RegraDeNegocioException("Escolha um profissional ativo.");
        }
        var ids = travados.stream().map(Profissional::getId).collect(Collectors.toSet());
        var conflitos = agendamentos.ativosNoPeriodo(inicio, fim).stream()
                .filter(a -> a.pendente() && ids.contains(a.getProfissional().getId())).count();
        if (conflitos > 0) {
            throw new RegraDeNegocioException("Há " + conflitos
                    + " atendimento(s) marcado(s) nesse período. Cancele antes de bloquear.");
        }
        String texto = motivo == null || motivo.isBlank() ? null : motivo.strip();
        if (texto != null && texto.length() > 120) {
            throw new RegraDeNegocioException("O motivo pode ter até 120 caracteres.");
        }
        travados.forEach(p -> bloqueios.save(new BloqueioAgenda(p, periodo, texto, profissionalId == null)));
    }

    public void desbloquear(long bloqueioId) {
        bloqueios.delete(bloqueios.findById(bloqueioId)
                .orElseThrow(() -> new NaoEncontradoException("Bloqueio não encontrado.")));
    }

    /** Horários futuros de um cliente que pediu exclusão são liberados, sem avisá-lo. */
    @EventListener
    void aoAnonimizar(ClienteAnonimizado evento) {
        var agora = clock.instant();
        agendamentos.futurosDoCliente(evento.clienteId(), agora, StatusAgendamento.PENDENTES)
                .forEach(a -> a.cancelar(agora));
    }

    /**
     * Trava antes de conferir: quem chegar depois espera esta transação terminar e já enxerga o novo
     * agendamento. A conferência refaz o cálculo completo, então também barra bloqueio, dia fechado e passado.
     */
    private Profissional travarProfissionalLivre(Pedido pedido, Instant inicio) {
        var naoFazem = recusados.profissionaisQueNaoFazem(pedido.servicoId());
        var candidatos = profissionais.travarAtivos(pedido.profissionalId()).stream()
                .filter(p -> !naoFazem.contains(p.getId())).toList();
        var fuso = barbearias.atual().fuso();
        var dia = inicio.atZone(fuso).toLocalDate();
        if (dia.isAfter(LocalDate.now(clock.withZone(fuso)).plusDays(DisponibilidadeService.DIAS_A_FRENTE))) {
            throw new HorarioIndisponivelException();
        }
        var livres = disponibilidade.livres(candidatos, disponibilidade.duracao(pedido), pedido.remarcandoId(),
                dia, dia.plusDays(1));
        var atendimentosNoDia = agendamentos
                .ocupacoes(dia.atStartOfDay(fuso).toInstant(), dia.plusDays(1).atStartOfDay(fuso).toInstant())
                .stream().collect(Collectors.groupingBy(AgendamentoRepository.Ocupacao::profissionalId, Collectors.counting()));
        return candidatos.stream()
                .filter(p -> livres.get(p.getId()).contains(inicio))
                .min(Comparator.comparingLong(p -> atendimentosNoDia.getOrDefault(p.getId(), 0L)))
                .orElseThrow(HorarioIndisponivelException::new);
    }

    private Agendamento obter(long id) {
        return agendamentos.buscarCompleto(id)
                .orElseThrow(() -> new NaoEncontradoException("Agendamento não encontrado."));
    }

    /** O id vem do botão do WhatsApp: um cliente nunca mexe no horário de outro. */
    private Agendamento doCliente(long id, long clienteId) {
        var agendamento = obter(id);
        if (agendamento.getCliente().getId() != clienteId) {
            throw new NaoEncontradoException("Agendamento não encontrado.");
        }
        return agendamento;
    }
}
