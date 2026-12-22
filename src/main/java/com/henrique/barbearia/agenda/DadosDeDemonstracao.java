package com.henrique.barbearia.agenda;

import com.henrique.barbearia.core.barbearia.BarbeariaRepository;
import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.cliente.Cliente;
import com.henrique.barbearia.core.cliente.ClienteService;
import com.henrique.barbearia.core.tenant.TenantContext;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Preenche a barbearia do ambiente local com clientes e horários fictícios, para demonstrar o painel.
 *
 * <p>Roda a cada subida no perfil {@code dev}, e só com o WhatsApp simulado: com a Meta de verdade, os lembretes
 * e convites dos jobs chegariam a números que podem existir. Recria apenas os agendamentos dos clientes de
 * demonstração (telefone {@value #PREFIXO_TELEFONE}xxxx), com datas relativas a agora, então a tela Hoje está
 * sempre cheia. O que foi feito pelo simulador ou pelo painel com outros clientes fica intacto.
 *
 * <p>O histórico é criado pelos métodos da própria entidade, que recebem o instante de cada passo: os serviços
 * usam o relógio e, com razão, não marcam horário no passado. Os horários saem da mesma
 * {@link CalculadoraDisponibilidade} que atende o cliente, então respeitam expediente, intervalo, bloqueios e
 * os serviços que cada profissional faz.
 */
@Slf4j
@Component
@Profile("dev")
@ConditionalOnBooleanProperty("app.demonstracao.ativa")
@ConditionalOnProperty(name = "app.whatsapp.provedor", havingValue = "simulado")
public class DadosDeDemonstracao {

    static final String PREFIXO_TELEFONE = "551198888";
    static final int FREQUENTES = 60;
    static final int SUMIDOS = 12;
    static final int DIAS_DE_HISTORICO = 30;
    static final int DIAS_DOS_SUMIDOS = 75;
    static final int DIAS_A_FRENTE = 7;
    /** Mesma semente, mesma demonstração: os números da apresentação não mudam de uma subida para outra. */
    private static final long SEMENTE = 42;

    private static final String[] NOMES = {"Lucas", "Mateus", "Gabriel", "Pedro", "Gustavo", "Rafael", "Felipe",
        "Bruno", "Thiago", "Leonardo", "Rodrigo", "Vinícius", "André", "Caio", "Diego", "Eduardo", "Fábio", "Henrique",
        "Igor", "João", "Kauã", "Marcelo", "Nicolas", "Otávio"};
    private static final String[] SOBRENOMES = {"Almeida", "Barbosa", "Cardoso", "Duarte", "Esteves", "Ferraz",
        "Gomes", "Holanda", "Ignácio", "Jardim", "Lacerda", "Moreira", "Nogueira", "Pacheco", "Queiroz", "Ribeiro",
        "Sampaio", "Teixeira"};
    private static final String[] PREFERENCIAS = {"Degradê navalhado, máquina 1 nas laterais",
        "Barba com toalha quente", "Prefere horário depois das 17h"};

    public record Resumo(int clientes, int agendamentos) {
    }

    private final String phoneNumberId;
    private final BarbeariaRepository barbeariasPorNumero;
    private final BarbeariaService barbearias;
    private final ClienteService clientes;
    private final CatalogoService catalogo;
    private final ExpedienteService expedientes;
    private final AgendamentoRepository agendamentos;
    private final BloqueioAgendaRepository bloqueios;
    private final EventoAgendaRepository historico;
    private final TransactionOperations transacao;
    private final Clock clock;

    public DadosDeDemonstracao(@Value("${app.demonstracao.phone-number-id}") String phoneNumberId,
                               BarbeariaRepository barbeariasPorNumero, BarbeariaService barbearias,
                               ClienteService clientes, CatalogoService catalogo, ExpedienteService expedientes,
                               AgendamentoRepository agendamentos, BloqueioAgendaRepository bloqueios,
                               EventoAgendaRepository historico, TransactionOperations transacao, Clock clock) {
        this.phoneNumberId = phoneNumberId;
        this.barbeariasPorNumero = barbeariasPorNumero;
        this.barbearias = barbearias;
        this.clientes = clientes;
        this.catalogo = catalogo;
        this.expedientes = expedientes;
        this.agendamentos = agendamentos;
        this.bloqueios = bloqueios;
        this.historico = historico;
        this.transacao = transacao;
        this.clock = clock;
    }

    /** Depois de todos os {@code ApplicationRunner}, inclusive o cadastro inicial que cria a barbearia. */
    @EventListener(ApplicationReadyEvent.class)
    public void aoSubir() {
        var barbearia = barbeariasPorNumero.findByWhatsappPhoneNumberIdAndAtivoTrue(phoneNumberId);
        if (barbearia.isEmpty()) {
            log.warn("Demonstração não criada: nenhuma barbearia ativa com o phone-number-id configurado");
            return;
        }
        long id = barbearia.get().getId();
        try {
            var resumo = TenantContext.executarComo(id, this::recriar);
            log.info("Demonstração: {} clientes e {} agendamentos fictícios na barbearia {}",
                    resumo.clientes(), resumo.agendamentos(), id);
        } catch (RuntimeException e) {
            // Por exemplo, alguém marcou pelo simulador o mesmo horário durante a subida. Tudo volta atrás.
            log.warn("Demonstração não criada na barbearia {}; o painel segue com os dados que já tinha", id, e);
        }
    }

    /** Recria a demonstração na barbearia do {@link TenantContext}, numa transação só. */
    public Resumo recriar() {
        return transacao.execute(t -> gerar());
    }

    private Resumo gerar() {
        var agora = clock.instant();
        var sorteio = new Random(SEMENTE);
        var frequentes = cadastrarClientes(1, FREQUENTES, agora);
        var sumidos = cadastrarClientes(FREQUENTES + 1, SUMIDOS, agora);
        var todos = new ArrayList<>(frequentes);
        todos.addAll(sumidos);
        agendamentos.apagarDosClientes(todos.stream().map(Cliente::getId).toList());

        var profissionais = catalogo.profissionaisAtivos();
        var servicosAtivos = catalogo.servicosAtivos();
        var semanas = expedientes.semanas(profissionais);
        var barbearia = barbearias.atual();
        ZoneId fuso = barbearia.fuso();
        Duration passo = barbearia.passoAgenda();
        LocalDate hoje = LocalDate.ofInstant(agora, fuso);
        LocalDate primeiroDia = hoje.minusDays(DIAS_DOS_SUMIDOS);
        LocalDate depoisDoUltimo = hoje.plusDays(DIAS_A_FRENTE + 1);

        var ocupados = ocupacoesAtuais(primeiroDia.atStartOfDay(fuso).toInstant(),
                depoisDoUltimo.atStartOfDay(fuso).toInstant());
        var agendaDoCliente = new HashMap<Long, List<Intervalo>>();
        int criados = 0;
        for (var dia = primeiroDia; dia.isBefore(depoisDoUltimo); dia = dia.plusDays(1)) {
            long distancia = dia.toEpochDay() - hoje.toEpochDay();
            double ocupacao = ocupacao(distancia);
            var publico = distancia < -DIAS_DE_HISTORICO ? sumidos : frequentes;
            for (var profissional : profissionais) {
                Set<Long> faz = catalogo.servicosDoProfissional(profissional.getId());
                var oferece = servicosAtivos.stream().filter(s -> faz.contains(s.getId())).toList();
                var turnos = ExpedienteService.turnos(semanas.get(profissional.getId()), dia, fuso);
                if (oferece.isEmpty() || turnos.isEmpty() || ocupacao == 0) {
                    continue;
                }
                var doProfissional = ocupados.computeIfAbsent(profissional.getId(), id -> new ArrayList<>());
                var cursor = turnos.getFirst().inicio();
                while (true) {
                    var servico = oferece.get(sorteio.nextInt(oferece.size()));
                    var livres = CalculadoraDisponibilidade.horariosLivres(turnos, servico.duracao(), passo,
                            doProfissional, cursor.minusSeconds(1));
                    if (livres.isEmpty()) {
                        break;
                    }
                    var horario = Intervalo.de(livres.getFirst(), servico.duracao());
                    var cliente = sorteio.nextDouble() < ocupacao
                            ? clienteLivre(publico, horario, agendaDoCliente, agora, sorteio) : null;
                    if (cliente == null) {
                        cursor = horario.inicio().plus(passo);
                        continue;
                    }
                    criar(cliente, profissional, servico, horario, agora, sorteio);
                    doProfissional.add(horario);
                    agendaDoCliente.computeIfAbsent(cliente.getId(), id -> new ArrayList<>()).add(horario);
                    criados++;
                    cursor = horario.fim();
                }
            }
        }
        todos.forEach(c -> c.registrarUltimaVisita(agendamentos.ultimaVisita(c.getId())));
        return new Resumo(todos.size(), criados);
    }

    /** O mês passado cheio, hoje bem cheio e a semana que vem esvaziando. Antes do mês, só os que sumiram. */
    static double ocupacao(long distanciaDeHoje) {
        if (distanciaDeHoje < -DIAS_DE_HISTORICO) {
            return 0.12;
        }
        if (distanciaDeHoje < 0) {
            return 0.50;
        }
        if (distanciaDeHoje == 0) {
            return 0.65;
        }
        return Math.max(0, 0.60 - distanciaDeHoje * 0.06);
    }

    private List<Cliente> cadastrarClientes(int primeiro, int quantidade, Instant agora) {
        var cadastrados = new ArrayList<Cliente>();
        for (int n = primeiro; n < primeiro + quantidade; n++) {
            String nome = NOMES[(n - 1) % NOMES.length] + " " + SOBRENOMES[(n - 1) * 7 % SOBRENOMES.length];
            var cliente = clientes.cadastrar(nome, PREFIXO_TELEFONE + "%04d".formatted(n));
            // Um em cada cinco não autorizou convites: a tela de sumidos mostra os dois casos. Só na primeira vez,
            // para não desfazer um PARAR respondido pelo simulador.
            if (cliente.getConsentimentoMensagens() == null) {
                cliente.registrarConsentimento(n % 5 != 0, agora);
            }
            if (n % 3 == 1) {
                clientes.anotarPreferencias(cliente.getId(), PREFERENCIAS[n / 3 % PREFERENCIAS.length]);
            }
            cadastrados.add(cliente);
        }
        return cadastrados;
    }

    private Map<Long, List<Intervalo>> ocupacoesAtuais(Instant de, Instant ate) {
        var ocupados = new HashMap<Long, List<Intervalo>>();
        agendamentos.ocupacoes(de, ate).forEach(o -> ocupados.computeIfAbsent(o.profissionalId(),
                id -> new ArrayList<>()).add(new Intervalo(o.inicio(), o.fim())));
        bloqueios.noPeriodo(de, ate).forEach(b -> ocupados.computeIfAbsent(b.getProfissional().getId(),
                id -> new ArrayList<>()).add(new Intervalo(b.getInicio(), b.getFim())));
        return ocupados;
    }

    /** Alguém do público que não está em outra cadeira nesse horário e não passou do limite de horários marcados. */
    private static Cliente clienteLivre(List<Cliente> publico, Intervalo horario, Map<Long, List<Intervalo>> agenda,
                                        Instant agora, Random sorteio) {
        int inicio = sorteio.nextInt(publico.size());
        for (int i = 0; i < publico.size(); i++) {
            var cliente = publico.get((inicio + i) % publico.size());
            var horarios = agenda.getOrDefault(cliente.getId(), List.of());
            long futuros = horarios.stream().filter(h -> h.inicio().isAfter(agora)).count();
            boolean noLimite = horario.inicio().isAfter(agora) && futuros >= AgendaService.MAXIMO_DE_PENDENTES;
            if (!noLimite && horarios.stream().noneMatch(horario::sobrepoe)) {
                return cliente;
            }
        }
        return null;
    }

    private void criar(Cliente cliente, Profissional profissional, Servico servico, Intervalo horario, Instant agora,
                       Random sorteio) {
        // Marcado de 1 a 10 dias antes, nunca depois de agora.
        var antecedencia = Duration.ofDays(1 + sorteio.nextInt(10)).minusMinutes(sorteio.nextInt(600));
        var marcadoEm = min(horario.inicio().minus(antecedencia), agora);
        var agendamento = agendamentos.save(new Agendamento(cliente, profissional, servico, horario.inicio(), marcadoEm));
        if (sorteio.nextDouble() < 0.72) {
            historico.save(new EventoAgenda(agendamento, EventoAgenda.Tipo.MARCADO_PELO_CLIENTE, null, marcadoEm));
        }

        double destino = sorteio.nextDouble();
        if (destino < 0.07) {
            // Cancelado pelo cliente entre a marcação e o horário (ou agora, se o horário ainda vai chegar).
            var canceladoEm = min(marcadoEm.plus(Duration.between(marcadoEm, horario.inicio()).dividedBy(2)), agora);
            agendamento.cancelar(canceladoEm);
            historico.save(new EventoAgenda(agendamento, EventoAgenda.Tipo.CANCELADO_PELO_CLIENTE, null, canceladoEm));
            return;
        }
        var confirmadoEm = horario.inicio().isAfter(agora) ? agora : horario.inicio().minus(Duration.ofHours(20));
        if (destino < 0.50 && confirmadoEm.isAfter(marcadoEm)) {
            agendamento.confirmar(confirmadoEm);
        }
        if (!horario.fim().isAfter(agora)) {
            agendamento.encerrar(destino > 0.93 ? StatusAgendamento.FALTOU : StatusAgendamento.CONCLUIDO, horario.fim());
        }
        // Na vida real o lembrete já teria saído. Sem isto, o job o mandaria de novo a cada subida.
        var lembrarEm = agendamento.getLembrarEm();
        if (agendamento.getStatus() == StatusAgendamento.AGENDADO && lembrarEm != null && !lembrarEm.isAfter(agora)
                && agendamentos.reservarLembrete(agendamento.getId(), TenantContext.atual(), agora) == 1) {
            historico.save(new EventoAgenda(agendamento, EventoAgenda.Tipo.LEMBRETE_ENVIADO, null, lembrarEm));
        }
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }
}
