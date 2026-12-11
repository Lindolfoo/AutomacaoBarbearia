package com.henrique.barbearia.agendador;

import static com.henrique.barbearia.suporte.ClienteWhatsApp.texto;
import static org.assertj.core.api.Assertions.assertThat;

import com.henrique.barbearia.agenda.StatusAgendamento;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Opcao;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Template;
import com.henrique.barbearia.suporte.BaseDeIntegracao;
import com.henrique.barbearia.suporte.ClienteWhatsApp;
import com.henrique.barbearia.suporte.Loja;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class JobsTest extends BaseDeIntegracao {

    @Autowired Jobs jobs;

    private Loja loja;
    private ClienteWhatsApp caio;
    private long cliente;

    @BeforeEach
    void criarClienteQueJaConversou() {
        loja = criarLoja();
        caio = novoContato(loja, "Caio");
        caio.digita("oi");
        cliente = jdbc.queryForObject("SELECT id FROM cliente WHERE telefone = ?", Long.class, caio.telefone());
    }

    @Test
    void lembreteSaiUmaVezSo24HorasAntes() throws Exception {
        long id = marcar(4, 10);

        irPara(3, 9, 59);
        jobs.lembrar();
        assertThat(templates("lembrete_agendamento")).isEmpty();

        irPara(3, 10, 0);
        aoMesmoTempo(() -> jobs.lembrar());
        jobs.lembrar();
        assertThat(templates("lembrete_agendamento")).singleElement().satisfies(t -> {
            assertThat(t.parametros()).containsExactly("Caio", loja.nome(), "quarta, 04/03, às 10:00", "Corte", "Ana");
            assertThat(t.botoes()).extracting(Opcao::id).containsExactly("confirmar:" + id, "remarcar:" + id, "cancelar:" + id);
        });

        // Remarcado para longe, o novo horário merece outro lembrete.
        executarEm(loja, () -> agenda.remarcar(id, cliente, loja.ana(), marco(6, 10, 0)));
        irPara(5, 10, 0);
        jobs.lembrar();
        assertThat(templates("lembrete_agendamento")).hasSize(2);
    }

    @Test
    void semLembreteParaQuemMarcouEmCimaDaHoraConfirmouOuCancelou() {
        marcar(3, 11);
        irPara(2, 12, 0);
        marcar(3, 9); // menos de 24 h
        long confirmado = marcar(4, 9);
        long cancelado = marcar(4, 10);
        executarEm(loja, () -> agenda.confirmar(confirmado, cliente));
        executarEm(loja, () -> agenda.cancelarPeloCliente(cancelado, cliente));

        irPara(3, 8, 0);
        jobs.lembrar();
        assertThat(templates("lembrete_agendamento")).extracting(t -> t.parametros().get(2))
                .containsExactly("terça, 03/03, às 11:00");
        irPara(3, 12, 0);
        jobs.lembrar();
        assertThat(templates("lembrete_agendamento")).hasSize(1);
    }

    @Test
    void falhaTemporariaVoltaParaAFilaEPermanenteNao() {
        marcar(4, 10);
        irPara(3, 10, 0);
        provedor.falharNoProximoEnvio(loja, true);
        jobs.lembrar();
        assertThat(templates("lembrete_agendamento")).isEmpty();
        jobs.lembrar();
        assertThat(templates("lembrete_agendamento")).hasSize(1);

        marcar(5, 10);
        irPara(4, 10, 0);
        provedor.falharNoProximoEnvio(loja, false);
        jobs.lembrar();
        jobs.lembrar();
        assertThat(templates("lembrete_agendamento")).hasSize(1);
    }

    @Test
    void botoesDoLembreteFuncionamForaDaJanela() {
        long id = marcar(6, 10);
        irPara(5, 10, 0);
        jobs.lembrar();

        assertThat(texto(caio.toca("Confirmo"))).contains("Te esperamos amanhã às");
        assertThat(agendamento(loja, id).status()).isEqualTo(StatusAgendamento.CONFIRMADO);
    }

    @Test
    void conviteRespeitaOsDiasDeAusenciaEOsTrintaDiasEntreConvites() {
        visitar();
        consentir(true);

        relogio.avancar(Duration.ofDays(29));
        jobs.reativar();
        assertThat(templates("convite_retorno")).isEmpty();

        relogio.avancar(Duration.ofDays(2));
        jobs.reativar();
        jobs.reativar();
        assertThat(templates("convite_retorno")).singleElement().satisfies(t -> {
            assertThat(t.parametros()).containsExactly("Caio", loja.nome());
            assertThat(t.botoes()).extracting(Opcao::titulo).containsExactly("Agendar horário", "PARAR");
        });

        relogio.avancar(Duration.ofDays(29));
        jobs.reativar();
        assertThat(templates("convite_retorno")).hasSize(1);
        relogio.avancar(Duration.ofDays(1));
        jobs.reativar();
        assertThat(templates("convite_retorno")).hasSize(2);

        // Recusou pelo botão do próprio convite.
        assertThat(texto(caio.toca("PARAR"))).contains("não vai mais receber");
        relogio.avancar(Duration.ofDays(31));
        jobs.reativar();
        assertThat(templates("convite_retorno")).hasSize(2);
    }

    @Test
    void semConviteParaQuemNaoAceitouOuJaTemHorarioMarcado() {
        visitar();
        relogio.avancar(Duration.ofDays(31));
        jobs.reativar();
        assertThat(templates("convite_retorno")).as("nunca respondeu").isEmpty();
        consentir(false);
        jobs.reativar();
        assertThat(templates("convite_retorno")).as("recusou").isEmpty();

        consentir(true);
        var futuro = relogio.instant().plus(Duration.ofDays(1)); // sexta-feira, 3 de abril, 10h
        long id = agendar(loja, cliente, loja.corte(), loja.ana(), futuro).id();
        jobs.reativar();
        assertThat(templates("convite_retorno")).as("já vai voltar").isEmpty();

        executarEm(loja, () -> agenda.cancelarPeloCliente(id, cliente));
        jobs.reativar();
        assertThat(templates("convite_retorno")).hasSize(1);
    }

    @Test
    void semConviteParaQuemVeioHaPoucoEODonoAindaNaoDeuBaixa() {
        visitar();
        consentir(true);
        irPara(26, 9, 0);
        long recente = marcar(27, 10);

        relogio.irPara(LocalDateTime.of(2026, 4, 2, 10, 0)); // 31 dias da última baixa, 6 do horário sem baixa
        jobs.reativar();
        assertThat(templates("convite_retorno")).isEmpty();

        executarEm(loja, () -> agenda.encerrar(recente, StatusAgendamento.FALTOU));
        jobs.reativar();
        assertThat(templates("convite_retorno")).as("faltou: continua sumido").hasSize(1);
    }

    @Test
    void roboRetomaAConversaParadaHaDozeHoras() {
        caio.digita("atendente");
        relogio.avancar(Duration.ofHours(11));
        caio.digita("alguém aí?"); // ainda ativa: a contagem recomeça
        relogio.avancar(Duration.ofHours(11));
        jobs.retomarConversas();
        assertThat(caio.digita("oi")).isEmpty();

        relogio.avancar(Duration.ofHours(12).plusMinutes(1));
        jobs.retomarConversas();
        assertThat(texto(caio.digita("oi"))).contains("O que você quer fazer?");
    }

    /** Atendimento concluído na segunda, 2 de março, às 10h. */
    private void visitar() {
        long id = marcar(2, 10);
        irPara(2, 10, 0);
        executarEm(loja, () -> agenda.encerrar(id, StatusAgendamento.CONCLUIDO));
    }

    private void consentir(boolean aceitou) {
        executarEm(loja, () -> clientes.registrarConsentimento(cliente, aceitou));
    }

    private long marcar(int dia, int hora) {
        return agendar(loja, cliente, loja.corte(), loja.ana(), marco(dia, hora, 0)).id();
    }

    private void irPara(int dia, int hora, int minuto) {
        relogio.irPara(LocalDateTime.of(2026, 3, dia, hora, minuto));
    }

    private List<Template> templates(String nome) {
        return caio.recebidas().stream().filter(Template.class::isInstance).map(Template.class::cast)
                .filter(t -> t.nome().equals(nome)).toList();
    }

    private static void aoMesmoTempo(Runnable tarefa) throws Exception {
        var largada = new CyclicBarrier(2);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var execucoes = List.of(1, 2).stream().map(i -> threads.submit(() -> {
                largada.await();
                tarefa.run();
                return null;
            })).toList();
            for (var execucao : execucoes) {
                execucao.get();
            }
        }
    }
}
