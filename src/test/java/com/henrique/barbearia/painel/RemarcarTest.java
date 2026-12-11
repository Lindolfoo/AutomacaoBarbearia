package com.henrique.barbearia.painel;

import static org.assertj.core.api.Assertions.assertThat;

import com.henrique.barbearia.agenda.StatusAgendamento;
import com.henrique.barbearia.agendador.LembreteService;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Botoes;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Template;
import com.henrique.barbearia.suporte.BaseDeIntegracao;
import com.henrique.barbearia.suporte.Loja;
import com.henrique.barbearia.suporte.Navegador;
import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** O dono muda o horário de um cliente pelo painel. */
class RemarcarTest extends BaseDeIntegracao {

    @Autowired private LembreteService lembretes;
    private Loja loja;
    private Navegador navegador;

    @BeforeEach
    void entrar() throws Exception {
        loja = criarLoja();
        navegador = novoNavegador().entrar(loja.dono().getEmail(), SENHA);
    }

    @Test
    void mudaODiaEOProfissionalEAvisaOCliente() throws Exception {
        var caio = novoContato(loja, "Caio");
        caio.digita("oi");
        long cliente = jdbc.queryForObject("SELECT id FROM cliente WHERE telefone = ?", Long.class, caio.telefone());
        long id = agendar(loja, cliente, loja.corte(), loja.ana(), marco(4, 10, 0)).id();
        executarEm(loja, () -> agenda.confirmar(id, cliente));
        String pagina = "/painel/agendamentos/" + id;

        assertThat(navegador.abrir(pagina).getContentAsString()).contains(pagina + "/remarcar");
        assertThat(navegador.abrir(pagina + "/remarcar").getContentAsString())
                .contains("value=\"2026-03-04\"", "value=\"10:00\"", "Corte · 30 min");
        assertThat(remarcar(id, loja.beto(), "2026-03-05", "18:40")).as("fora do expediente: o dono decide").isEqualTo(pagina);

        assertThat(navegador.texto(pagina)).contains("Horário alterado para qui, 05/03 às 18:40, com Beto.", "Aguardando");
        assertThat(agendamento(loja, id).inicio()).isEqualTo(marco(5, 18, 40));
        assertThat(agendamento(loja, id).status()).as("precisa confirmar de novo").isEqualTo(StatusAgendamento.AGENDADO);
        assertThat(caio.recebidas().getLast()).isInstanceOf(Botoes.class);
        assertThat(caio.recebidas().getLast().resumo()).contains("mudou para quinta, 05/03, às 18:40, com Beto");
        assertThat(navegador.texto("/painel/resumo")).as("não foi o cliente que avisou").contains("Nenhum horário foi cancelado ou remarcado pelos clientes");

        relogio.irPara(LocalDateTime.of(2026, 3, 4, 18, 45));
        executarEm(loja, lembretes::enviarPendentes);
        assertThat(caio.recebidas().getLast()).isInstanceOfSatisfying(Template.class,
                t -> assertThat(t.parametros()).contains("quinta, 05/03, às 18:40"));
    }

    @Test
    void clienteQueNuncaEscreveuRecebeOModeloAprovado() throws Exception {
        long cliente = criarCliente(loja, "Davi");
        long id = agendar(loja, cliente, loja.corte(), loja.ana(), marco(4, 10, 0)).id();
        navegador.abrir("/painel/agendamentos/" + id + "/remarcar");
        remarcar(id, loja.ana(), "2026-03-04", "10:10"); // encosta no próprio horário antigo
        assertThat(provedor.enviadasPela(loja)).singleElement().extracting(e -> e.mensagem())
                .isInstanceOfSatisfying(Template.class, t -> {
                    assertThat(t.nome()).isEqualTo("agendamento_alterado");
                    assertThat(t.parametros()).containsExactly("Davi", loja.nome(), "quarta, 04/03, às 10:10", "Ana");
                });
    }

    @Test
    void recusaHorarioOcupadoPassadoOuIgual() throws Exception {
        long cliente = criarCliente(loja, "Davi");
        long id = agendar(loja, cliente, loja.corte(), loja.ana(), marco(4, 10, 0)).id();
        agendar(loja, cliente, loja.corte(), loja.beto(), marco(4, 10, 0));
        executarEm(loja, () -> agenda.bloquear(loja.ana(), marco(4, 14, 0), marco(4, 15, 0), null));
        navegador.abrir("/painel/agendamentos/" + id + "/remarcar");

        assertThat(erro(id, loja.beto(), "2026-03-04", "10:20")).contains("Beto já tem compromisso nesse horário. Corte leva 30 minutos.");
        assertThat(erro(id, loja.ana(), "2026-03-04", "13:45")).contains("Ana já tem compromisso");
        assertThat(erro(id, loja.ana(), "2026-03-04", "10:00")).contains("Escolha outro horário");
        assertThat(erro(id, loja.ana(), "2026-03-01", "10:00")).contains("já passou");
        assertThat(agendamento(loja, id).inicio()).isEqualTo(marco(4, 10, 0));
        assertThat(provedor.enviadasPela(loja)).isEmpty();
    }

    @Test
    void clienteAtrasadoPodeSerRemarcadoMasAtendimentoEncerradoNao() throws Exception {
        long id = agendar(loja, criarCliente(loja, "Davi"), loja.corte(), loja.ana(), marco(2, 9, 0)).id();
        relogio.avancar(Duration.ofMinutes(80)); // 9h20
        navegador.abrir("/painel/agendamentos/" + id);
        remarcar(id, loja.ana(), "2026-03-02", "09:20");
        assertThat(agendamento(loja, id).inicio()).isEqualTo(marco(2, 9, 20));

        relogio.avancar(Duration.ofMinutes(10));
        executarEm(loja, () -> agenda.encerrar(id, StatusAgendamento.CONCLUIDO));
        assertThat(erro(id, loja.ana(), "2026-03-03", "09:20")).contains("não está mais ativo");
        assertThat(navegador.abrir("/painel/agendamentos/" + id + "/remarcar").getRedirectedUrl()).isEqualTo("/painel");
    }

    private String remarcar(long id, long profissional, String dia, String hora) throws Exception {
        var resposta = navegador.enviar("/painel/agendamentos/" + id + "/remarcar",
                "profissionalId", "" + profissional, "dia", dia, "hora", hora);
        aguardarProcessamento();
        return resposta.getRedirectedUrl();
    }

    private String erro(long id, long profissional, String dia, String hora) throws Exception {
        return navegador.enviarHtmx("/painel/agendamentos/" + id + "/remarcar",
                "profissionalId", "" + profissional, "dia", dia, "hora", hora).getContentAsString();
    }
}
