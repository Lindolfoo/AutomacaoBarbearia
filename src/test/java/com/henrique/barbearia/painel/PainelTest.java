package com.henrique.barbearia.painel;

import static org.assertj.core.api.Assertions.assertThat;

import com.henrique.barbearia.agenda.StatusAgendamento;
import com.henrique.barbearia.agendador.LembreteService;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Template;
import com.henrique.barbearia.suporte.BaseDeIntegracao;
import com.henrique.barbearia.suporte.Loja;
import com.henrique.barbearia.suporte.Navegador;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class PainelTest extends BaseDeIntegracao {

    @Autowired private LembreteService lembretes;
    private Loja loja;
    private Navegador navegador;

    @BeforeEach
    void entrar() throws Exception {
        loja = criarLoja();
        navegador = novoNavegador().entrar(loja.dono().getEmail(), SENHA);
    }

    @Test
    void todasAsTelasAbrem() throws Exception {
        var telas = Map.of(
                "/painel", "segunda, 2 de março", "/painel/agenda", "março 2026", "/painel/clientes", "Nenhum cliente",
                "/painel/conversas", "Conversas", "/painel/resumo", "2 a 7 de março", "/painel/ajustes", "Segunda",
                "/painel/servicos", "Corte", "/painel/profissionais", "Ana", "/painel/conta", "Senha atual",
                "/painel/encaixe", "Encaixar cliente");
        for (var tela : telas.entrySet()) {
            var resposta = navegador.abrir(tela.getKey());
            assertThat(resposta.getStatus()).as(tela.getKey()).isEqualTo(200);
            assertThat(resposta.getContentAsString()).as(tela.getKey())
                    .containsIgnoringCase(tela.getValue()).contains("</html>", "Usar tema claro");
        }
    }

    @Test
    void temaEscolhidoFicaNoAparelhoEVoltaParaAMesmaPagina() throws Exception {
        assertThat(navegador.abrir("/painel/agenda?dia=2026-03-03").getContentAsString()).contains("data-tema=\"escuro\"");

        var troca = navegador.enviar("/tema", "tema", "claro");
        assertThat(troca.getRedirectedUrl()).isEqualTo("/painel/agenda?dia=2026-03-03");
        assertThat(navegador.abrir("/painel").getContentAsString()).contains("data-tema=\"claro\"", "Usar tema escuro");

        navegador.enviar("/tema", "tema", "\"><script>");
        assertThat(navegador.abrir("/painel").getContentAsString()).contains("data-tema=\"escuro\"");
    }

    /** Os campos de data do navegador só aceitam ISO: em outro formato aparecem vazios e o formulário não envia. */
    @Test
    void bloqueioVemComDatasSugeridasNoFormatoDoNavegadorEPodeSerLiberado() throws Exception {
        assertThat(navegador.abrir("/painel/bloqueios/novo?dia=2026-03-03").getContentAsString())
                .contains("value=\"2026-03-03T12:00\"", "value=\"2026-03-03T13:00\"");

        navegador.enviar("/painel/bloqueios", "profissionalId", "" + loja.ana(),
                "inicio", "2026-03-03T14:00", "fim", "2026-03-03T15:00", "motivo", "Curso");
        String agenda = navegador.abrir("/painel/agenda?dia=2026-03-03").getContentAsString();
        assertThat(agenda).contains("Horário bloqueado.", "Curso", "+ Livre 13:00", "+ Livre 15:00");

        String bloqueio = trecho(agenda, "/painel/bloqueios/\\d+");
        assertThat(navegador.abrir(bloqueio).getContentAsString()).contains("Curso", "ter, 03/03 às 14:00");
        navegador.enviar(bloqueio + "/remover", "dia", "2026-03-03");
        assertThat(navegador.abrir("/painel/agenda?dia=2026-03-03").getContentAsString())
                .contains("Horário liberado.").doesNotContain("Curso", "+ Livre 15:00");
    }

    @Test
    void hojeMostraOAtendimentoAtualEABaixaAtualizaOsNumeros() throws Exception {
        long caio = criarCliente(loja, "Caio");
        long id = agendar(loja, caio, loja.corte(), loja.ana(), marco(2, 9, 0)).id();
        executarEm(loja, () -> agenda.confirmar(id, caio));
        agendar(loja, criarCliente(loja, "Davi"), loja.barba(), loja.beto(), marco(2, 10, 0));
        assertThat(texto("/painel")).contains("2 agendados 1 confirmou R$ 60 previsto", "Caio Corte · Ana Confirmou",
                "Davi Barba · Beto Aguardando", "Encaixar").doesNotContain("Agora", "Concluído");

        var cedo = navegador.enviarHtmx("/painel/agendamentos/" + id + "/concluir");
        assertThat(cedo.getHeader("HX-Retarget")).isEqualTo("#aviso");
        assertThat(cedo.getContentAsString()).contains("O atendimento ainda não começou.");

        relogio.avancar(Duration.ofMinutes(70)); // 9h10
        assertThat(texto("/painel")).contains("Agora · 09:00 com Ana · 30 min Caio Corte · R$ 35 Concluído Faltou");
        assertThat(texto("/painel?profissional=" + loja.beto())).contains("2 agendados", "Davi").doesNotContain("Caio");

        relogio.avancar(Duration.ofMinutes(30)); // 9h40: terminou e ninguém deu baixa
        assertThat(texto("/painel")).contains("Falta dar baixa Caio").doesNotContain("Agora");
        assertThat(navegador.enviar("/painel/agendamentos/" + id + "/concluir").getRedirectedUrl()).isEqualTo("/painel");
        assertThat(agendamento(loja, id).status()).isEqualTo(StatusAgendamento.CONCLUIDO);
        assertThat(texto("/painel")).contains("2 agendados 1 confirmou R$ 60 previsto", "Encerrados 09:00 Caio R$ 35");

        navegador.abrir("/painel/agendamentos/" + id);
        navegador.enviar("/painel/agendamentos/" + id + "/falta"); // corrige o toque errado
        assertThat(texto("/painel")).contains("R$ 25 previsto", "Caio Faltou");
    }

    @Test
    void encaixeDeClienteNovoApareceNaAgendaERecebeLembrete() throws Exception {
        var resposta = navegador.enviar("/painel/encaixe", "nome", "Enzo", "telefone", "(11) 97777-0001",
                "servicoId", "" + loja.corte(), "profissionalId", "" + loja.ana(), "dia", "2026-03-04", "hora", "18:10");
        aguardarProcessamento();
        assertThat(resposta.getRedirectedUrl()).isEqualTo("/painel/agenda?dia=2026-03-04");
        assertThat(provedor.enviadasPela(loja)).as("nunca escreveu: só o modelo aprovado pode chegar").isEmpty();
        assertThat(texto("/painel/agenda?dia=2026-03-04")).as("fora do expediente, a grade estica")
                .contains("Enzo marcado para qua, 04/03 às 18:10", "19h", "18:10 Enzo Corte");

        relogio.irPara(LocalDateTime.of(2026, 3, 3, 18, 15));
        executarEm(loja, lembretes::enviarPendentes);
        assertThat(provedor.recebidasPor(loja, "5511977770001")).singleElement()
                .isInstanceOfSatisfying(Template.class, t -> assertThat(t.nome()).isEqualTo("lembrete_agendamento"));
    }

    @Test
    void encaixeSemTelefoneOuEmHorarioOcupado() throws Exception {
        String[] campos = {"nome", "Enzo", "telefone", "", "servicoId", "" + loja.barba(), "profissionalId", "" + loja.ana(),
                "dia", "2026-03-04", "hora", "10:00"};
        navegador.enviar("/painel/encaixe", campos);
        relogio.irPara(LocalDateTime.of(2026, 3, 3, 10, 0));
        executarEm(loja, lembretes::enviarPendentes);
        assertThat(provedor.enviadasPela(loja)).as("sem telefone, sem lembrete").isEmpty();

        navegador.entrar(loja.dono().getEmail(), SENHA);
        campos[1] = "Fábio";
        campos[11] = "10:30";
        assertThat(navegador.enviarHtmx("/painel/encaixe", campos).getContentAsString())
                .contains("Ana já tem compromisso nesse horário. Barba leva 60 minutos.");
        assertThat(em(loja, () -> clientes.buscar("Fábio"))).as("cadastro desfeito").isEmpty();
        campos[9] = "2026-03-02";
        assertThat(navegador.enviarHtmx("/painel/encaixe", campos).getContentAsString()).contains("Esse horário já passou.");
    }

    @Test
    void fichaMostraHistoricoEGuardaPreferencias() throws Exception {
        long caio = criarCliente(loja, "Caio Prado");
        long veio = agendar(loja, caio, loja.corte(), loja.ana(), marco(2, 9, 0)).id();
        long faltou = agendar(loja, caio, loja.barba(), loja.ana(), marco(3, 9, 0)).id();
        agendar(loja, caio, loja.corte(), loja.beto(), marco(5, 15, 0));
        relogio.irPara(LocalDateTime.of(2026, 3, 4, 10, 0));
        executarEm(loja, () -> {
            agenda.encerrar(veio, StatusAgendamento.CONCLUIDO);
            agenda.encerrar(faltou, StatusAgendamento.FALTOU);
        });
        navegador.entrar(loja.dono().getEmail(), SENHA);
        String ficha = "/painel/clientes/" + caio;
        assertThat(texto(ficha)).contains("CP Caio Prado", "desde mar/2026", "1 visita 2d desde a última 1 falta",
                "Próximo horário Amanhã, 15:00 · Corte Aguardando", "3 mar · Barba Faltou 2 mar · Corte R$ 35");

        navegador.enviar(ficha + "/preferencias", "preferencias", "Máquina 1 <b>nos lados</b>");
        assertThat(navegador.abrir(ficha).getContentAsString())
                .contains("Preferências salvas.", "Máquina 1 &lt;b&gt;nos lados&lt;/b&gt;");
        navegador.enviar(ficha + "/preferencias", "preferencias", "x".repeat(501));
        assertThat(navegador.abrir(ficha).getContentAsString()).contains("até 500 caracteres", "Máquina 1");

        navegador.enviar(ficha + "/anonimizar");
        assertThat(jdbc.queryForObject("SELECT preferencias FROM cliente WHERE id = ?", String.class, caio)).isNull();
        assertThat(navegador.abrir(ficha).getRedirectedUrl()).isEqualTo("/painel");
    }

    @Test
    void resumoContaLembretesHorariosRecuperadosEAtendimentosPorDia() throws Exception {
        var caio = novoContato(loja, "Caio");
        caio.digita("oi");
        long cliente = jdbc.queryForObject("SELECT id FROM cliente WHERE barbearia_id = ?", Long.class, loja.id());
        long veio = agendar(loja, cliente, loja.corte(), loja.ana(), marco(2, 9, 0)).id();
        long remarcado = agendar(loja, cliente, loja.corte(), loja.ana(), marco(4, 9, 0)).id();
        long cancelado = agendar(loja, cliente, loja.corte(), loja.ana(), marco(4, 10, 0)).id();
        long peloDono = agendar(loja, cliente, loja.corte(), loja.ana(), marco(4, 11, 0)).id();
        relogio.irPara(LocalDateTime.of(2026, 3, 3, 9, 30));
        executarEm(loja, lembretes::enviarPendentes); // só o das 9h de amanhã
        executarEm(loja, () -> {
            agenda.encerrar(veio, StatusAgendamento.CONCLUIDO);
            agenda.remarcar(remarcado, cliente, loja.ana(), marco(6, 9, 0));
            agenda.cancelarPeloCliente(cancelado, cliente);
            agenda.cancelarPelaBarbearia(peloDono);
        });
        navegador.entrar(loja.dono().getEmail(), SENHA);

        assertThat(texto("/painel/resumo")).contains("Faturamento", "R$ 35 1 atendimento 0 faltas", "1 lembrete enviado.",
                "2 horários foram cancelados ou remarcados a tempo", "1 seg 0 ter 0 qua 0 qui 0 sex 0 sáb",
                "Ninguém sumido").doesNotContain("dom");
        assertThat(texto("/painel/resumo?dia=2026-02-25")).contains("23 a 28 de fevereiro", "0 lembretes enviados.");
    }

    @Test
    void donoConvidaSumidoUmaVezESoComAutorizacao() throws Exception {
        var caio = novoContato(loja, "Caio");
        caio.digita("oi");
        long cliente = jdbc.queryForObject("SELECT id FROM cliente WHERE barbearia_id = ?", Long.class, loja.id());
        long veio = agendar(loja, cliente, loja.corte(), loja.ana(), marco(2, 9, 0)).id();
        relogio.irPara(LocalDateTime.of(2026, 3, 2, 10, 0));
        executarEm(loja, () -> agenda.encerrar(veio, StatusAgendamento.CONCLUIDO));
        relogio.avancar(Duration.ofDays(31));
        navegador.entrar(loja.dono().getEmail(), SENHA);
        String convidar = "/painel/clientes/" + cliente + "/convidar";
        int antes = caio.recebidas().size();

        assertThat(texto("/painel/resumo")).contains("Caio última visita há 31 dias Não autorizou convites");
        assertThat(navegador.enviarHtmx(convidar).getContentAsString()).contains("não autorizou convites");
        assertThat(caio.recebidas()).hasSize(antes);

        executarEm(loja, () -> clientes.registrarConsentimento(cliente, true));
        provedor.falharNoProximoEnvio(loja, true);
        assertThat(navegador.enviarHtmx(convidar).getContentAsString()).contains("O WhatsApp não aceitou a mensagem");
        assertThat(navegador.abrir("/painel/resumo").getContentAsString()).as("falhou: pode tentar de novo").contains(convidar);

        assertThat(navegador.enviar(convidar).getRedirectedUrl()).isEqualTo("/painel/resumo");
        assertThat(caio.recebidas().getLast()).isInstanceOfSatisfying(Template.class,
                t -> assertThat(t.nome()).isEqualTo("convite_retorno"));
        assertThat(navegador.abrir("/painel/resumo").getContentAsString()).contains("Convite enviado.").doesNotContain(convidar);
        assertThat(navegador.enviarHtmx(convidar).getContentAsString()).contains("já foi convidado");
        assertThat(caio.recebidas()).hasSize(antes + 1);
    }

    @Test
    void barbeiroUsaHojeEAgendaSemVerFaturamentoNemFicha() throws Exception {
        long caio = criarCliente(loja, "Caio");
        long id = agendar(loja, caio, loja.corte(), loja.ana(), marco(2, 9, 0)).id();
        navegador.entrar(loja.barbeiro().getEmail(), SENHA);

        assertThat(navegador.abrir("/painel").getContentAsString()).contains("Caio", "confirmaram")
                .doesNotContain("previsto", "/painel/clientes", "/painel/resumo", "/painel/ajustes");
        assertThat(navegador.abrir("/painel/agendamentos/" + id).getContentAsString())
                .as("login sem cadastro de profissional ligado só olha").contains("Caio")
                .doesNotContain("Ver ficha", "Cancelar horário", "Remarcar");
        assertThat(navegador.abrir("/painel").getContentAsString()).doesNotContain("Novo encaixe");
        assertThat(navegador.abrir("/painel/agenda").getContentAsString()).doesNotContain("Bloquear horário");
        assertThat(navegador.abrir("/painel/clientes/" + caio).getStatus()).isEqualTo(403);
    }

    @Test
    void responderAssumeAConversaESoFuncionaDentroDaJanela() throws Exception {
        var caio = novoContato(loja, "Caio");
        caio.digita("oi");
        String conversa = "/painel/conversas/"
                + jdbc.queryForObject("SELECT id FROM conversa WHERE barbearia_id = ?", Long.class, loja.id());
        assertThat(navegador.abrir(conversa).getContentAsString()).contains("Caio", "oi", "O que você quer fazer?");

        navegador.enviar(conversa + "/responder", "texto", "Oi, aqui é o dono");
        assertThat(caio.recebidas().getLast().resumo()).isEqualTo("Oi, aqui é o dono");
        assertThat(caio.digita("obrigado")).as("robô pausado").isEmpty();

        navegador.enviar(conversa + "/retomar");
        assertThat(caio.digita("obrigado")).isNotEmpty();

        relogio.avancar(Duration.ofHours(24));
        navegador.entrar(loja.dono().getEmail(), SENHA);
        navegador.abrir(conversa);
        int antes = caio.recebidas().size();
        navegador.enviar(conversa + "/responder", "texto", "tarde demais");
        assertThat(navegador.abrir(conversa).getContentAsString()).contains("aviso-erro", "até 24 h depois");
        assertThat(caio.recebidas()).hasSize(antes);
    }

    @Test
    void mudancaDeExpedienteValeParaAAgenda() throws Exception {
        navegador.abrir("/painel/ajustes");
        navegador.enviar("/painel/ajustes/funcionamento",
                "TUESDAY.aberto", "on", "TUESDAY.abre", "10:00", "TUESDAY.fecha", "11:00",
                "SUNDAY.abre", "09:00", "SUNDAY.fecha", "18:00"); // sem "aberto" = fechado
        assertThat(navegador.abrir("/painel/ajustes").getContentAsString()).contains("Alterações salvas.");

        var caio = novoContato(loja, "Caio");
        caio.tocaNoId("menu:agendar");
        caio.toca("Corte", "Ana");
        assertThat(caio.titulosNaTela()).containsExactly("ter, 03/03", "ter, 10/03", "ter, 17/03", "ter, 24/03", "ter, 31/03");
        caio.toca("ter, 03/03");
        assertThat(caio.titulosNaTela()).containsExactly("10:00", "10:30", "Escolher outro dia");
    }

    /** Com o fuso do JDBC em UTC, 22:00 era gravado como 01:00 e o expediente voltava trocado. */
    @Test
    void expedienteAteTardeVoltaIgualComAJvmNoFusoDeSaoPaulo() throws Exception {
        var fusoOriginal = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/Sao_Paulo"));
        try {
            navegador.abrir("/painel/ajustes");
            navegador.enviar("/painel/ajustes/funcionamento", "TUESDAY.aberto", "on", "TUESDAY.abre", "13:00",
                    "TUESDAY.fecha", "22:00", "TUESDAY.intervaloInicio", "18:00", "TUESDAY.intervaloFim", "19:30");

            assertThat(jdbc.queryForList("""
                    SELECT concat_ws(' ', dia_semana, abre::text, intervalo_inicio::text, intervalo_fim::text, fecha::text)
                    FROM horario_funcionamento WHERE barbearia_id = ?
                    """, String.class, loja.id())).containsExactly("TUESDAY 13:00:00 18:00:00 19:30:00 22:00:00");
            assertThat(navegador.abrir("/painel/ajustes").getContentAsString())
                    .contains("Alterações salvas.", "value=\"13:00\"", "value=\"18:00\"", "value=\"19:30\"", "value=\"22:00\"");
            assertThat(agendar(loja, criarCliente(loja, "Caio"), loja.corte(), loja.ana(), marco(3, 21, 30)).fim())
                    .isEqualTo(marco(3, 22, 0));
        } finally {
            TimeZone.setDefault(fusoOriginal);
        }
    }

    @Test
    void agendaMostraIntervaloLivresEDiaFechado() throws Exception {
        String terca = texto("/painel/agenda?dia=2026-03-03");
        assertThat(terca).contains("seg 2 ter 3 qua 4 qui 5 sex 6 sáb 7", "Intervalo", "+ Livre 09:00", "+ Livre 13:00")
                .doesNotContain("dom 8");
        assertThat(texto("/painel/agenda?dia=2026-03-08")).contains("dom 8", "não abre neste dia");
    }

    @Test
    void desativarProfissionalAvisaQuantosHorariosFuturosRestam() throws Exception {
        long cliente = criarCliente(loja, "Caio");
        long passado = agendar(loja, cliente, loja.corte(), loja.ana(), marco(2, 9, 0)).id();
        agendar(loja, cliente, loja.corte(), loja.ana(), marco(3, 9, 0));
        long cancelado = agendar(loja, cliente, loja.corte(), loja.ana(), marco(3, 10, 0)).id();
        executarEm(loja, () -> agenda.cancelarPelaBarbearia(cancelado));
        relogio.avancar(Duration.ofMinutes(61));
        navegador.entrar(loja.dono().getEmail(), SENHA);

        navegador.abrir("/painel/profissionais");
        navegador.enviar("/painel/profissionais/" + loja.ana(), "nome", "Ana");
        assertThat(texto("/painel/profissionais/" + loja.ana())).contains("Ainda há 1 horário(s)");
        assertThat(agendamento(loja, passado).pendente()).isTrue();

        navegador.enviar("/painel/profissionais/" + loja.beto(), "nome", "Beto");
        assertThat(texto("/painel/profissionais/" + loja.beto())).contains("Alterações salvas.").doesNotContain("Ainda há");
    }

    @Test
    void donoEAvisadoNoWhatsAppPessoalQuandoPedemAtendente() throws Exception {
        var caio = novoContato(loja, "Caio");
        caio.digita("atendente");
        assertThat(provedor.enviadasPela(loja)).as("sem número cadastrado, só responde ao cliente").hasSize(1);

        navegador.abrir("/painel/ajustes");
        configurarAvisos("123");
        assertThat(navegador.abrir("/painel/ajustes").getContentAsString()).contains("Confira o telefone: informe o DDD");
        configurarAvisos("(11) 91990-4130");
        assertThat(navegador.abrir("/painel/ajustes").getContentAsString()).contains("value=\"(11) 91990-4130\"");

        var davi = novoContato(loja, "Davi");
        davi.digita("quero um atendente");
        davi.digita("atendente!!"); // já está na fila: não avisa de novo
        assertThat(provedor.recebidasPor(loja, "5511919904130")).singleElement()
                .isInstanceOfSatisfying(Template.class, t -> {
                    assertThat(t.nome()).isEqualTo("cliente_aguardando");
                    assertThat(t.parametros()).containsExactly("Davi", loja.nome());
                });

        configurarAvisos("");
        novoContato(loja, "Enzo").digita("atendente");
        assertThat(provedor.recebidasPor(loja, "5511919904130")).as("número apagado").hasSize(1);
    }

    private void configurarAvisos(String telefone) throws Exception {
        navegador.enviar("/painel/ajustes/geral", "nome", loja.nome(), "endereco", "Rua 1", "telefoneAvisos", telefone,
                "passoAgendaMin", "30", "diasReativacao", "30", "horasPausaHumano", "12");
    }

    private String texto(String url) throws Exception {
        return navegador.texto(url);
    }

    private static String trecho(String html, String expressao) {
        var achado = Pattern.compile(expressao).matcher(html);
        assertThat(achado.find()).as(expressao).isTrue();
        return achado.group();
    }
}
