package com.henrique.barbearia.painel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.henrique.barbearia.agenda.HorarioIndisponivelException;
import com.henrique.barbearia.suporte.BaseDeIntegracao;
import com.henrique.barbearia.suporte.Loja;
import com.henrique.barbearia.suporte.Navegador;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ProfissionaisTest extends BaseDeIntegracao {

    private Loja loja;
    private Navegador navegador;
    private String ana;

    @BeforeEach
    void entrar() throws Exception {
        loja = criarLoja();
        navegador = novoNavegador().entrar(loja.dono().getEmail(), SENHA);
        ana = "/painel/profissionais/" + loja.ana();
    }

    @Test
    void horarioProprioMudaOQueORoboOfereceSoParaEle() throws Exception {
        assertThat(navegador.texto(ana)).contains("Ana", "Igual ao da barbearia", "Horário próprio", "Terça");
        navegador.enviar(ana + "/horario", "proprio", "true",
                "TUESDAY.aberto", "on", "TUESDAY.abre", "08:00", "TUESDAY.fecha", "11:00", // a barbearia abre às 9h
                "SUNDAY.aberto", "on", "SUNDAY.abre", "09:00", "SUNDAY.fecha", "12:00"); // e fecha no domingo
        assertThat(navegador.texto(ana)).contains("Horário salvo.").doesNotContain("ficaram fora");
        assertThat(navegador.abrir(ana).getContentAsString()).as("mostra o que o dono digitou").contains("value=\"08:00\"");

        var caio = novoContato(loja, "Caio");
        caio.tocaNoId("menu:agendar");
        caio.toca("Corte", "Ana");
        assertThat(caio.titulosNaTela()).containsExactly("ter, 03/03", "ter, 10/03", "ter, 17/03", "ter, 24/03", "ter, 31/03");
        caio.toca("ter, 03/03");
        assertThat(caio.titulosNaTela()).containsExactly("09:00", "09:30", "10:00", "10:30", "Escolher outro dia");

        assertThat(navegador.texto("/painel/agenda?dia=2026-03-03")).contains("Fora do horário", "Intervalo");
        assertThat(navegador.texto("/painel/agenda?dia=2026-03-04")).contains("Folga", "+ Livre 09:00");
        long cliente = criarCliente(loja, "Davi");
        assertThatThrownBy(() -> agendar(loja, cliente, loja.corte(), loja.ana(), marco(4, 9, 0)))
                .isInstanceOf(HorarioIndisponivelException.class);
        assertThat(agendar(loja, cliente, loja.corte(), null, marco(4, 9, 0)).profissional()).isEqualTo("Beto");

        navegador.abrir(ana);
        navegador.enviar(ana + "/horario", "proprio", "false");
        assertThat(agendar(loja, cliente, loja.corte(), loja.ana(), marco(4, 9, 0)).profissional()).isEqualTo("Ana");
        assertThat(navegador.abrir(ana).getContentAsString()).as("o horário próprio fica guardado").contains("value=\"08:00\"");
    }

    @Test
    void avisaQuandoOHorarioNovoDeixaAtendimentosDeFora() throws Exception {
        long cliente = criarCliente(loja, "Caio");
        long fica = agendar(loja, cliente, loja.corte(), loja.ana(), marco(3, 9, 0)).id();
        agendar(loja, cliente, loja.corte(), loja.ana(), marco(3, 17, 0));
        agendar(loja, cliente, loja.corte(), loja.ana(), marco(4, 9, 0));
        agendar(loja, cliente, loja.corte(), loja.beto(), marco(4, 9, 0));

        navegador.abrir(ana);
        navegador.enviar(ana + "/horario", "proprio", "true",
                "TUESDAY.aberto", "on", "TUESDAY.abre", "09:00", "TUESDAY.fecha", "17:00");
        assertThat(navegador.texto(ana)).contains("2 atendimento(s) já marcado(s) ficaram fora");
        assertThat(agendamento(loja, fica).pendente()).isTrue();
    }

    @Test
    void horarioInvalidoNaoApagaOAnterior() throws Exception {
        navegador.abrir(ana);
        navegador.enviar(ana + "/horario", "proprio", "true", "TUESDAY.aberto", "on", "TUESDAY.abre", "10:00", "TUESDAY.fecha", "11:00");
        navegador.abrir(ana);
        navegador.enviar(ana + "/horario", "proprio", "true");
        assertThat(navegador.texto(ana)).contains("Marque pelo menos um dia de trabalho.");
        navegador.enviar(ana + "/horario", "proprio", "true", "MONDAY.aberto", "on", "MONDAY.abre", "11:00", "MONDAY.fecha", "10:00");
        assertThat(navegador.texto(ana)).contains("O horário de abrir deve ser antes do de fechar.");
        assertThat(jdbc.queryForList("SELECT dia_semana FROM horario_profissional WHERE profissional_id = ?", String.class, loja.ana()))
                .containsExactly("TUESDAY");
    }
}
