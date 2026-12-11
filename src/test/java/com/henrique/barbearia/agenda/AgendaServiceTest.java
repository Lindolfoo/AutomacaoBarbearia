package com.henrique.barbearia.agenda;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.henrique.barbearia.agenda.DisponibilidadeService.Pedido;
import com.henrique.barbearia.shared.NaoEncontradoException;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import com.henrique.barbearia.suporte.BaseDeIntegracao;
import com.henrique.barbearia.suporte.Loja;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionOperations;

class AgendaServiceTest extends BaseDeIntegracao {

    private static final LocalDate TERCA = LocalDate.of(2026, 3, 3);

    @Autowired DisponibilidadeService disponibilidade;
    @Autowired CatalogoService catalogo;
    @Autowired TransactionOperations transacao;

    private Loja loja;

    @BeforeEach
    void criarBarbearia() {
        loja = criarLoja();
    }

    @Test
    void naoPermiteDoisClientesNoMesmoHorario() throws Exception {
        assertThat(agendarAoMesmoTempo(8, loja.ana())).hasSize(1);
        assertThat(ativosNoBanco()).isEqualTo(1);
    }

    @Test
    void qualquerUmSimultaneoNaoPassaDoNumeroDeProfissionais() throws Exception {
        var marcados = agendarAoMesmoTempo(8, null);

        assertThat(marcados).extracting(AgendamentoView::profissionalId)
                .containsExactlyInAnyOrder(loja.ana(), loja.beto());
        assertThat(ativosNoBanco()).isEqualTo(2);
    }

    @Test
    void bancoRecusaSobreposicaoMesmoSemPassarPeloServico() {
        long cliente = criarCliente(loja, "Caio");
        inserir(cliente, marco(3, 10, 0), 60, "AGENDADO");

        assertThatThrownBy(() -> inserir(cliente, marco(3, 10, 30), 30, "AGENDADO"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("agendamento_sem_sobreposicao");
        assertThatCode(() -> {
            inserir(cliente, marco(3, 11, 0), 30, "AGENDADO");
            inserir(cliente, marco(3, 10, 30), 30, "CANCELADO");
        }).as("encostado ou cancelado não conflita").doesNotThrowAnyException();
    }

    @Test
    void qualquerUmFicaComQuemTemMenosAtendimentosNoDia() {
        long cliente = criarCliente(loja, "Caio");
        agendar(loja, cliente, loja.corte(), loja.ana(), marco(3, 9, 0));

        assertThat(agendar(loja, cliente, loja.corte(), null, marco(3, 10, 0)).profissional()).isEqualTo("Beto");
        agendar(loja, cliente, loja.corte(), loja.beto(), marco(3, 11, 0));
        assertThat(agendar(loja, cliente, loja.corte(), null, marco(3, 14, 0)).profissional()).isEqualTo("Ana");
        // Com Ana ocupada às 14h, só sobra o Beto, mesmo empatado.
        assertThat(agendar(loja, cliente, loja.corte(), null, marco(3, 14, 0)).profissional()).isEqualTo("Beto");
    }

    @Test
    void recusaHorarioQueNaoSeriaOferecido() {
        long cliente = criarCliente(loja, "Caio");
        var invalidos = List.of(
                marco(2, 7, 30),   // já passou
                marco(3, 8, 30),   // antes de abrir
                marco(3, 12, 0),   // almoço
                marco(3, 17, 45),  // fora do passo e não cabe
                marco(8, 10, 0),   // domingo
                marco(2, 10, 0).plus(Duration.ofDays(35)));

        for (var inicio : invalidos) {
            assertThatThrownBy(() -> agendar(loja, cliente, loja.corte(), loja.ana(), inicio)).as("%s", inicio)
                    .isInstanceOf(HorarioIndisponivelException.class);
        }
        executarEm(loja, () -> catalogo.alterarServico(loja.corte(), "Corte", 30, BigDecimal.TEN, false));
        assertThatThrownBy(() -> agendar(loja, cliente, loja.corte(), loja.ana(), marco(3, 10, 0)))
                .isInstanceOf(RegraDeNegocioException.class);
    }

    @Test
    void remarcarMoveOHorarioELiberaOAntigo() {
        long cliente = criarCliente(loja, "Caio");
        long id = agendar(loja, cliente, loja.barba(), loja.ana(), marco(3, 10, 0)).id();

        // Pode invadir o próprio horário antigo: ele conta como livre.
        executarEm(loja, () -> agenda.remarcar(id, cliente, loja.ana(), marco(3, 10, 30)));
        assertThat(agendamento(loja, id).inicio()).isEqualTo(marco(3, 10, 30));
        assertThat(agendamento(loja, id).fim()).isEqualTo(marco(3, 11, 30));

        executarEm(loja, () -> agenda.remarcar(id, cliente, loja.beto(), marco(4, 15, 0)));
        var remarcado = agendamento(loja, id);
        assertThat(remarcado.inicio()).isEqualTo(marco(4, 15, 0));
        assertThat(remarcado.profissional()).isEqualTo("Beto");
        assertThat(livres(loja.ana())).contains(marco(3, 10, 0), marco(3, 10, 30), marco(3, 11, 0));
        assertThat(ativosNoBanco()).isEqualTo(1);
    }

    @Test
    void remarcarParaHorarioOcupadoMantemOOriginal() {
        long cliente = criarCliente(loja, "Caio");
        long id = agendar(loja, cliente, loja.corte(), loja.ana(), marco(3, 10, 0)).id();
        agendar(loja, criarCliente(loja, "Davi"), loja.corte(), loja.ana(), marco(3, 11, 0));

        assertThatThrownBy(() -> em(loja, () -> agenda.remarcar(id, cliente, loja.ana(), marco(3, 11, 0))))
                .isInstanceOf(HorarioIndisponivelException.class);
        assertThat(agendamento(loja, id).inicio()).isEqualTo(marco(3, 10, 0));
    }

    @Test
    void cancelarLiberaOHorario() {
        long cliente = criarCliente(loja, "Caio");
        long id = agendar(loja, cliente, loja.corte(), loja.ana(), marco(3, 10, 0)).id();
        assertThat(livres(loja.ana())).doesNotContain(marco(3, 10, 0));

        executarEm(loja, () -> agenda.cancelarPeloCliente(id, cliente));

        assertThat(livres(loja.ana())).contains(marco(3, 10, 0));
        assertThatCode(() -> agendar(loja, cliente, loja.corte(), loja.ana(), marco(3, 10, 0)))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> executarEm(loja, () -> agenda.cancelarPeloCliente(id, cliente)))
                .isInstanceOf(RegraDeNegocioException.class);
    }

    @Test
    void clienteNaoMexeNoHorarioDeOutro() {
        long dono = criarCliente(loja, "Caio");
        long intruso = criarCliente(loja, "Davi");
        var antes = agendar(loja, dono, loja.corte(), loja.ana(), marco(3, 10, 0));

        assertThatThrownBy(() -> em(loja, () -> agenda.remarcar(antes.id(), intruso, null, marco(3, 11, 0))))
                .isInstanceOf(NaoEncontradoException.class);
        assertThatThrownBy(() -> executarEm(loja, () -> agenda.cancelarPeloCliente(antes.id(), intruso)))
                .isInstanceOf(NaoEncontradoException.class);
        assertThatThrownBy(() -> executarEm(loja, () -> agenda.confirmar(antes.id(), intruso)))
                .isInstanceOf(NaoEncontradoException.class);
        assertThat(agendamento(loja, antes.id())).isEqualTo(antes);
    }

    @Test
    void bloqueioComConflitoERecusadoESemConflitoFechaOHorario() {
        agendar(loja, criarCliente(loja, "Caio"), loja.corte(), loja.ana(), marco(3, 10, 0));

        // Para todos: um único conflito impede o bloqueio inteiro.
        assertThatThrownBy(() -> bloquear(null, marco(3, 9, 0), marco(3, 10, 15)))
                .isInstanceOf(RegraDeNegocioException.class).hasMessageContaining("1 atendimento(s)");
        assertThat(em(loja, () -> consulta.bloqueios(TERCA, TERCA.plusDays(1)))).isEmpty();

        bloquear(loja.ana(), marco(3, 10, 30), marco(3, 12, 0));
        assertThat(livres(loja.ana())).contains(marco(3, 9, 30)).doesNotContain(marco(3, 10, 30), marco(3, 11, 30));
        assertThat(livres(loja.beto())).contains(marco(3, 10, 30));
        assertThatThrownBy(() -> agendar(loja, criarCliente(loja, "Davi"), loja.corte(), loja.ana(), marco(3, 11, 0)))
                .isInstanceOf(HorarioIndisponivelException.class);

        long bloqueio = em(loja, () -> consulta.bloqueios(TERCA, TERCA.plusDays(1))).getFirst().id();
        executarEm(loja, () -> agenda.desbloquear(bloqueio));
        assertThat(livres(loja.ana())).contains(marco(3, 11, 0));
    }

    @Test
    void ultimaVisitaAcompanhaOsAtendimentosConcluidos() {
        long cliente = criarCliente(loja, "Caio");
        long primeiro = agendar(loja, cliente, loja.corte(), loja.ana(), marco(3, 10, 0)).id();
        long segundo = agendar(loja, cliente, loja.corte(), loja.ana(), marco(4, 10, 0)).id();
        assertThatThrownBy(() -> encerrar(primeiro, StatusAgendamento.CONCLUIDO)).as("ainda não começou")
                .isInstanceOf(RegraDeNegocioException.class);

        relogio.irPara(LocalDateTime.of(2026, 3, 4, 11, 0));
        encerrar(primeiro, StatusAgendamento.CONCLUIDO);
        assertThat(ultimaVisita(cliente)).isEqualTo(marco(3, 10, 0));
        encerrar(segundo, StatusAgendamento.CONCLUIDO);
        assertThat(ultimaVisita(cliente)).isEqualTo(marco(4, 10, 0));
        // Dar baixa no mais antigo depois não pode retroceder a data.
        encerrar(primeiro, StatusAgendamento.CONCLUIDO);
        assertThat(ultimaVisita(cliente)).isEqualTo(marco(4, 10, 0));

        // Correção de um toque errado.
        encerrar(segundo, StatusAgendamento.FALTOU);
        assertThat(ultimaVisita(cliente)).isEqualTo(marco(3, 10, 0));
        encerrar(primeiro, StatusAgendamento.FALTOU);
        assertThat(ultimaVisita(cliente)).isNull();
    }

    @Test
    void relatorioSomaSoASemanaNoFusoDaBarbearia() {
        long cliente = criarCliente(loja, "Caio");
        long corte = agendar(loja, cliente, loja.corte(), loja.ana(), marco(2, 9, 0)).id();
        long barba = agendar(loja, cliente, loja.barba(), loja.ana(), marco(2, 10, 0)).id();
        long falta = agendar(loja, cliente, loja.corte(), loja.ana(), marco(2, 11, 0)).id();
        long cancelado = agendar(loja, cliente, loja.corte(), loja.ana(), marco(6, 9, 0)).id();
        executarEm(loja, () -> agenda.cancelarPelaBarbearia(cancelado));
        agendar(loja, cliente, loja.corte(), loja.ana(), marco(6, 10, 0));
        long confirmado = agendar(loja, cliente, loja.barba(), loja.ana(), marco(6, 14, 0)).id();
        executarEm(loja, () -> agenda.confirmar(confirmado, cliente));
        relogio.irPara(LocalDateTime.of(2026, 3, 2, 13, 0));
        encerrar(corte, StatusAgendamento.CONCLUIDO);
        encerrar(barba, StatusAgendamento.CONCLUIDO);
        encerrar(falta, StatusAgendamento.FALTOU);
        // Já é outro dia em UTC, mas não na barbearia.
        inserir(cliente, marco(8, 23, 0), 30, "CONCLUIDO"); // domingo desta semana
        inserir(cliente, marco(1, 23, 0), 30, "CONCLUIDO"); // domingo da semana passada
        inserir(cliente, marco(9, 0, 0), 30, "CONCLUIDO");  // segunda que vem
        // Reajuste não muda o que já foi marcado.
        executarEm(loja, () -> catalogo.alterarServico(loja.corte(), "Corte", 30, new BigDecimal("99.00"), true));

        var relatorio = em(loja, () -> consulta.relatorioDaSemana(LocalDate.of(2026, 3, 5)));

        assertThat(relatorio.inicio()).isEqualTo(LocalDate.of(2026, 3, 2));
        assertThat(relatorio.fim()).isEqualTo(LocalDate.of(2026, 3, 8));
        assertThat(relatorio.concluidos()).isEqualTo(3);
        assertThat(relatorio.faturamento()).isEqualByComparingTo("70.00"); // 35 + 25 + 10
        assertThat(relatorio.faltas()).isEqualTo(1);
        assertThat(relatorio.percentualDeFaltas()).isEqualTo(25);
        assertThat(relatorio.cancelados()).isEqualTo(1);
        assertThat(relatorio.pendentes()).isEqualTo(2);
        assertThat(relatorio.previsto()).isEqualByComparingTo("60.00");
    }

    @Test
    void clienteTemNoMaximoCincoHorariosPendentes() {
        long cliente = criarCliente(loja, "Caio");
        var ids = new ArrayList<Long>();
        for (int hora = 13; hora < 18; hora++) {
            ids.add(agendar(loja, cliente, loja.corte(), loja.ana(), marco(3, hora, 0)).id());
        }

        assertThatThrownBy(() -> agendar(loja, cliente, loja.corte(), loja.ana(), marco(4, 10, 0)))
                .isInstanceOf(RegraDeNegocioException.class).hasMessageContaining("já tem 5 horários");
        // Remarcar não aumenta o total, e o limite é de cada cliente.
        executarEm(loja, () -> agenda.remarcar(ids.getFirst(), cliente, loja.ana(), marco(4, 10, 0)));
        agendar(loja, criarCliente(loja, "Davi"), loja.corte(), loja.beto(), marco(4, 10, 0));

        executarEm(loja, () -> agenda.cancelarPeloCliente(ids.getLast(), cliente));
        assertThatCode(() -> agendar(loja, cliente, loja.corte(), loja.ana(), marco(4, 11, 0))).doesNotThrowAnyException();
    }

    /** A conferência não pode confiar no que a transação leu antes de travar o profissional. */
    @Test
    void enxergaRemarcacaoFeitaDepoisDeATransacaoTerLidoAAgenda() {
        long caio = criarCliente(loja, "Caio");
        long davi = criarCliente(loja, "Davi");
        long id = agendar(loja, caio, loja.corte(), loja.ana(), marco(3, 10, 0)).id();

        var marcado = em(loja, () -> transacao.execute(t -> {
            assertThat(consulta.agendamentos(TERCA, TERCA.plusDays(1))).hasSize(1);
            emOutraTransacao(() -> agenda.remarcar(id, caio, loja.ana(), marco(3, 11, 0)));
            assertThatThrownBy(() -> agenda.agendar(davi, loja.corte(), loja.ana(), marco(3, 11, 0)))
                    .isInstanceOf(HorarioIndisponivelException.class);
            return agenda.agendar(davi, loja.corte(), loja.ana(), marco(3, 10, 0));
        }));

        assertThat(marcado.inicio()).isEqualTo(marco(3, 10, 0));
        assertThat(ativosNoBanco()).isEqualTo(2);
    }

    @Test
    void remarcarRearmaOLembreteMesmoSeOJobMarcouNoMeio() {
        long cliente = criarCliente(loja, "Caio");
        long id = agendar(loja, cliente, loja.corte(), loja.ana(), marco(4, 10, 0)).id();

        executarEm(loja, () -> transacao.executeWithoutResult(t -> {
            consulta.buscar(id); // a remarcação já leu "lembrete não enviado"
            emOutraTransacao(() -> jdbc.update("UPDATE agendamento SET lembrete_enviado = true WHERE id = ?", id));
            agenda.remarcar(id, cliente, loja.ana(), marco(6, 10, 0));
        }));

        assertThat(jdbc.queryForObject("SELECT lembrete_enviado FROM agendamento WHERE id = ?", Boolean.class, id)).isFalse();
    }

    private void emOutraTransacao(Runnable acao) {
        CompletableFuture.runAsync(() -> executarEm(loja, acao)).join();
    }

    /** Cada tentativa é de um cliente diferente, todas para terça às 10h. Devolve as que passaram. */
    private List<AgendamentoView> agendarAoMesmoTempo(int tentativas, Long profissional) throws Exception {
        var ids = new ArrayList<Long>();
        for (int i = 0; i < tentativas; i++) {
            ids.add(criarCliente(loja, "Cliente " + i));
        }
        var largada = new CyclicBarrier(tentativas);
        var marcados = new ArrayList<AgendamentoView>();
        try (var threads = Executors.newFixedThreadPool(tentativas)) {
            var resultados = new ArrayList<Future<AgendamentoView>>();
            for (long cliente : ids) {
                resultados.add(threads.submit(() -> {
                    largada.await();
                    return agendar(loja, cliente, loja.corte(), profissional, marco(3, 10, 0));
                }));
            }
            for (var resultado : resultados) {
                try {
                    marcados.add(resultado.get());
                } catch (ExecutionException e) {
                    // Quem perde recebe o aviso amigável, não um erro do banco.
                    assertThat(e.getCause()).isInstanceOf(HorarioIndisponivelException.class);
                }
            }
        }
        return marcados;
    }

    private void inserir(long cliente, Instant inicio, int minutos, String status) {
        jdbc.update("""
                INSERT INTO agendamento (barbearia_id, cliente_id, profissional_id, servico_id, inicio, fim, preco,
                                         status, criado_em)
                VALUES (?, ?, ?, ?, ?, ?, 10, ?, now())
                """, loja.id(), cliente, loja.ana(), loja.corte(), utc(inicio),
                utc(inicio.plus(Duration.ofMinutes(minutos))), status);
    }

    private static OffsetDateTime utc(Instant instante) {
        return instante.atOffset(ZoneOffset.UTC);
    }

    private void bloquear(Long profissional, Instant inicio, Instant fim) {
        executarEm(loja, () -> agenda.bloquear(profissional, inicio, fim, "Folga"));
    }

    private void encerrar(long id, StatusAgendamento resultado) {
        executarEm(loja, () -> agenda.encerrar(id, resultado));
    }

    private List<Instant> livres(long profissional) {
        return em(loja, () -> disponibilidade.horariosDoDia(new Pedido(loja.corte(), profissional, null), TERCA));
    }

    private Instant ultimaVisita(long cliente) {
        var valor = jdbc.queryForObject("SELECT ultima_visita FROM cliente WHERE id = ?", OffsetDateTime.class, cliente);
        return valor == null ? null : valor.toInstant();
    }

    private int ativosNoBanco() {
        return jdbc.queryForObject("SELECT count(*) FROM agendamento WHERE barbearia_id = ? AND status <> 'CANCELADO'",
                Integer.class, loja.id());
    }
}
