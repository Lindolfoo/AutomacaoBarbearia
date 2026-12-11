package com.henrique.barbearia.mensageria.fluxo;

import static com.henrique.barbearia.suporte.ClienteWhatsApp.texto;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.henrique.barbearia.agenda.AgendamentoView;
import com.henrique.barbearia.agenda.CatalogoService;
import com.henrique.barbearia.agenda.StatusAgendamento;
import com.henrique.barbearia.mensageria.conversa.ConversaService;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Botoes;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Opcao;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Template;
import com.henrique.barbearia.shared.ConfiguracaoGeral;
import com.henrique.barbearia.suporte.BaseDeIntegracao;
import com.henrique.barbearia.suporte.ClienteWhatsApp;
import com.henrique.barbearia.suporte.Loja;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** O robô visto pelo cliente. Os limites da Meta (10 linhas, 3 botões) são conferidos pela classe base em todo envio. */
class ConversaTest extends BaseDeIntegracao {

    private static final String MENU = "O que você quer fazer?";

    @Autowired CatalogoService catalogo;
    @Autowired ConversaService conversas;
    @Autowired @Qualifier(ConfiguracaoGeral.EXECUTOR_MENSAGENS) ThreadPoolTaskExecutor executorMensagens;

    private Loja loja;
    private ClienteWhatsApp caio;

    @BeforeEach
    void criarBarbearia() {
        loja = criarLoja();
        caio = novoContato(loja, "Caio");
    }

    @Test
    void agendaDoMenuAteAConfirmacao() {
        assertThat(texto(caio.digita("oi"))).contains("Oi, Caio!", loja.nome());
        assertThat(caio.titulosNaTela()).containsExactly("Agendar horário", "Meus horários", "Falar com atendente");
        caio.toca("Agendar horário");
        assertThat(caio.opcoesNaTela()).extracting(Opcao::titulo).containsExactly("Corte", "Barba");
        assertThat(caio.opcoesNaTela().getFirst().descricao()).contains("30 min", "35,00");
        caio.toca("Corte");
        assertThat(caio.titulosNaTela()).containsExactly("Qualquer um", "Ana", "Beto");
        caio.toca("Ana");
        assertThat(caio.titulosNaTela()).startsWith("seg, 02/03", "ter, 03/03");
        caio.toca("ter, 03/03");
        assertThat(caio.titulosNaTela()).startsWith("09:00", "09:30").endsWith("Ver mais opções", "Escolher outro dia");

        var respostas = caio.toca("09:30");

        var marcado = unicoAgendamento();
        assertThat(marcado.inicio()).isEqualTo(marco(3, 9, 30));
        assertThat(marcado.profissional()).isEqualTo("Ana");
        assertThat(marcado.servico()).isEqualTo("Corte");
        assertThat(estado()).isEqualTo("AGENDADO");
        assertThat(respostas).hasSize(2);
        assertThat(respostas.getFirst().resumo())
                .contains("Pronto, Caio! Marcado: *terça, 03/03, às 09:30*, Corte com Ana, R$ 35,00.", loja.nome(),
                        "Lembro você na véspera.");

        // Só pergunta do consentimento na primeira vez.
        caio.toca("Pode sim");
        assertThat(consentimento()).isTrue();
        caio.digita("oi");
        caio.toca("Agendar horário", "Corte", "Ana", "ter, 03/03");
        assertThat(caio.toca("10:00")).singleElement().asString().contains("Marcado:");
    }

    @Test
    void paginacaoMostraTodasAsOpcoesSemRepetir() {
        for (int i = 1; i <= 23; i++) {
            String nome = "Serviço número " + i + " com um nome bem comprido para a lista";
            executarEm(loja, () -> catalogo.criarServico(nome, 30, BigDecimal.TEN));
        }
        caio.tocaNoId("menu:agendar");

        var vistos = new ArrayList<String>();
        for (int pagina = 0; pagina < 3; pagina++) {
            assertThat(caio.opcoesNaTela()).hasSizeLessThanOrEqualTo(10);
            vistos.addAll(caio.opcoesNaTela().stream().map(Opcao::id).filter(id -> id.startsWith("servico:")).toList());
            caio.toca(pagina < 2 ? "Ver mais opções" : "Voltar ao começo");
        }

        assertThat(vistos).doesNotHaveDuplicates()
                .containsExactlyElementsOf(em(loja, catalogo::servicosAtivos).stream().map(s -> "servico:" + s.getId()).toList());
        assertThat(caio.titulosNaTela()).startsWith("Corte");
    }

    @Test
    void horariosDeUmDiaInteiroCabemEmDuasPaginas() {
        caio.tocaNoId("menu:agendar");
        caio.toca("Corte", "Ana", "ter, 03/03");
        assertThat(caio.titulosNaTela()).containsExactly("09:00", "09:30", "10:00", "10:30", "11:00", "11:30",
                "13:00", "13:30", "Ver mais opções", "Escolher outro dia");
        caio.toca("Ver mais opções");
        assertThat(caio.titulosNaTela()).containsExactly("14:00", "14:30", "15:00", "15:30", "16:00", "16:30",
                "17:00", "17:30", "Voltar ao começo", "Escolher outro dia");
        caio.toca("Escolher outro dia");
        assertThat(caio.titulosNaTela()).startsWith("seg, 02/03");
    }

    @Test
    void quemDigitaEmVezDeTocarTambemConsegueAgendar() {
        caio.tocaNoId("menu:agendar");
        for (String digitado : List.of("CORTE!", "qualquer um", "ter 03/03", "17:30")) {
            caio.digita(digitado);
        }
        assertThat(unicoAgendamento().inicio()).isEqualTo(marco(3, 17, 30));
    }

    @Test
    void textoNaoEntendidoRepeteAPerguntaDaEtapa() {
        caio.tocaNoId("menu:agendar");
        caio.toca("Corte");

        assertThat(texto(caio.digita("sei lá"))).contains("Não entendi", "Com quem você prefere?");
        caio.toca("Ana");
        assertThat(estado()).isEqualTo("ESCOLHENDO_DIA");
    }

    /** Botão antigo, adulterado ou de outra versão: o cliente sempre recebe alguma resposta. */
    @ParameterizedTest
    @CsvSource({
            "ESCOLHENDO_SERVICO, servico:999999999", "ESCOLHENDO_SERVICO, servico:abc",
            "ESCOLHENDO_SERVICO, pagina:999", "ESCOLHENDO_SERVICO, pagina:x", "ESCOLHENDO_SERVICO, sem-separador",
            "ESCOLHENDO_PROFISSIONAL, profissional:999999999",
            "ESCOLHENDO_DIA, dia:ontem", "ESCOLHENDO_DIA, dia:2026-03-01",
            "ESCOLHENDO_HORARIO, horario:abc", "ESCOLHENDO_HORARIO, horario:1",
            "INICIO, confirmar:999999999", "INICIO, cancelar:abc", "INICIO, remarcar:99999999999999999999999",
            "INICIO, menu:inexistente", "INICIO, horario:1772541000"
    })
    void acaoInvalidaNaoDeixaOClienteSemResposta(String etapa, String acao) {
        irAte(etapa);

        assertThat(caio.tocaNoId(acao)).isNotEmpty();
        assertThat(caio.opcoesNaTela()).isNotEmpty();
        assertThat(agendamentos()).isEmpty();
    }

    @Test
    void instanteForaDoLimiteNaoDeixaOClienteSemResposta() {
        irAte("ESCOLHENDO_HORARIO");
        assertThat(caio.tocaNoId("horario:" + Long.MAX_VALUE + "@" + loja.corte() + "." + loja.ana() + ".null")).isNotEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"quero falar com um atendente", "HUMANO", "botao"})
    void atendenteSilenciaORobo(String pedido) {
        caio.digita("oi");
        assertThat(texto(pedido.equals("botao") ? caio.toca("Falar com atendente") : caio.digita(pedido)))
                .contains("Alguém da barbearia vai responder");

        assertThat(caio.digita("oi?")).isEmpty();
        assertThat(caio.digita("agendar")).isEmpty();
        assertThat(caio.tocaNoId("menu:atendente")).isEmpty();
        assertThat(caio.tocaNoId("dia:2026-03-03")).isEmpty();
        assertThat(em(loja, conversas::aguardandoAtendente)).isEqualTo(1);
    }

    @Test
    void confirmarCancelarEConsentirFuncionamSemTirarAConversaDoAtendente() {
        caio.digita("atendente");
        long id = agendar(loja, clienteId(), loja.corte(), loja.ana(), marco(4, 10, 0)).id();

        assertThat(texto(caio.tocaNoId("consentimento:sim"))).contains("Combinado");
        assertThat(consentimento()).isTrue();
        assertThat(texto(caio.digita("Parar"))).contains("não vai mais receber");
        assertThat(consentimento()).isFalse();
        assertThat(texto(caio.tocaNoId("confirmar:" + id))).contains("Perfeito! Te esperamos quarta, 04/03, às 10:00.");
        assertThat(texto(caio.tocaNoId("cancelar:" + id))).contains("foi cancelado");
        assertThat(agendamento(loja, id).status()).isEqualTo(StatusAgendamento.CANCELADO);

        assertThat(caio.digita("oi")).as("continua com o atendente").isEmpty();
        assertThat(em(loja, conversas::aguardandoAtendente)).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"digita, Menu, O que você quer fazer?", "toca, menu:agendar, Qual serviço", "toca, menu:meus, Estes são os seus horários",
            "toca, remarcar:, Para qual dia você quer mudar?", "toca, agendamento:, qua"})
    void quemEscolheORoboDeNovoSaiDaPausa(String como, String oque, String resposta) {
        caio.digita("atendente");
        long id = agendar(loja, clienteId(), loja.corte(), loja.ana(), marco(4, 10, 0)).id();

        var respostas = como.equals("digita") ? caio.digita(oque) : caio.tocaNoId(oque.endsWith(":") ? oque + id : oque);

        assertThat(texto(respostas)).contains(resposta);
        assertThat(em(loja, conversas::aguardandoAtendente)).isZero();
        assertThat(caio.digita("oi")).isNotEmpty();
    }

    @Test
    void pararRegistraARecusaSemPerderAEscolha() {
        caio.tocaNoId("menu:agendar");
        caio.toca("Corte", "Ana");

        assertThat(texto(caio.digita("PARAR"))).contains("não vai mais receber");
        assertThat(consentimento()).isFalse();

        caio.toca("ter, 03/03", "09:00");
        assertThat(unicoAgendamento().inicio()).isEqualTo(marco(3, 9, 0));
        assertThat(caio.recebidas().getLast().resumo()).as("não pergunta de novo").contains("Marcado:");
    }

    @Test
    void menuRecomecaDeQualquerEtapa() {
        irAte("ESCOLHENDO_HORARIO");
        assertThat(texto(caio.digita("Menu"))).contains(MENU);
        assertThat(estado()).isEqualTo("INICIO");
    }

    @Test
    void escolhaAbandonadaRecomecaDoMenu() {
        irAte("ESCOLHENDO_HORARIO");
        relogio.avancar(Duration.ofHours(5));
        assertThat(texto(caio.digita("e agora"))).contains("Horários livres");

        relogio.avancar(Duration.ofHours(7));
        assertThat(texto(caio.toca("09:00"))).contains(MENU);
        assertThat(agendamentos()).isEmpty();
    }

    @Test
    void remarcaPelosMeusHorarios() {
        irAte("ESCOLHENDO_HORARIO");
        caio.toca("09:00");
        long id = unicoAgendamento().id();

        caio.digita("menu");
        caio.toca("Meus horários", "ter, 03/03 às 09:00", "Remarcar", "qua, 04/03");
        assertThat(texto(caio.toca("10:00"))).contains("Mudei para: *quarta, 04/03, às 10:00*");

        assertThat(unicoAgendamento().id()).isEqualTo(id);
        assertThat(unicoAgendamento().inicio()).isEqualTo(marco(4, 10, 0));
        assertThat(estado()).isEqualTo("AGENDADO");
    }

    @Test
    void cancelaPelosMeusHorarios() {
        caio.digita("oi");
        caio.toca("Meus horários");
        assertThat(texto(caio.recebidas())).contains("Você não tem horário marcado");
        long id = agendar(loja, clienteId(), loja.corte(), loja.ana(), marco(3, 10, 0)).id();

        caio.digita("menu");
        caio.toca("Meus horários", "ter, 03/03 às 10:00");
        assertThat(texto(caio.toca("Cancelar"))).contains("terça, 03/03, às 10:00", "cancelado");
        assertThat(agendamento(loja, id).status()).isEqualTo(StatusAgendamento.CANCELADO);

        // Tocar de novo no mesmo botão antigo.
        assertThat(texto(caio.tocaNoId("cancelar:" + id))).contains("não está mais ativo");
    }

    @Test
    void botaoComHorarioDeOutroClienteNaoFunciona() {
        long outro = criarCliente(loja, "Davi");
        long id = agendar(loja, outro, loja.corte(), loja.ana(), marco(3, 10, 0)).id();

        for (String acao : List.of("cancelar:", "confirmar:", "remarcar:", "agendamento:")) {
            assertThat(texto(caio.tocaNoId(acao + id))).contains("Não encontrei esse horário").doesNotContain("Davi");
        }
        assertThat(agendamento(loja, id).status()).isEqualTo(StatusAgendamento.AGENDADO);
    }

    @Test
    void horarioOcupadoNoMeioDoCaminhoOfereceOsQueSobraram() {
        irAte("ESCOLHENDO_HORARIO");
        agendar(loja, criarCliente(loja, "Davi"), loja.corte(), loja.ana(), marco(3, 9, 0));

        assertThat(texto(caio.toca("09:00"))).contains("acabou de ser ocupado", "Horários livres");
        assertThat(caio.titulosNaTela()).startsWith("09:30");
        caio.toca("09:30");
        assertThat(agendamentosDe(clienteId())).singleElement()
                .extracting(AgendamentoView::inicio).isEqualTo(marco(3, 9, 30));
    }

    @Test
    void diaQueLotouNoMeioDoCaminhoVoltaParaAEscolhaDoDia() {
        irAte("ESCOLHENDO_DIA");
        executarEm(loja, () -> agenda.bloquear(loja.ana(), marco(3, 0, 0), marco(4, 0, 0), null));

        assertThat(texto(caio.toca("ter, 03/03"))).contains("Não há mais horários livres em ter, 03/03", "Para qual dia?");
        assertThat(caio.titulosNaTela()).contains("qua, 04/03").doesNotContain("ter, 03/03");
    }

    @Test
    void tocarEmListaAnteriorTrocaAEscolha() {
        irAte("ESCOLHENDO_HORARIO");
        assertThat(texto(caio.tocaNoId("dia:2026-03-05"))).contains("Horários livres em *qui, 05/03*");
        assertThat(texto(caio.tocaNoId("profissional:" + loja.beto()))).contains("Para qual dia?");
        assertThat(texto(caio.tocaNoId("servico:" + loja.barba()))).contains("Com quem você prefere?");
        caio.toca("Beto", "ter, 03/03", "09:00");

        var marcado = unicoAgendamento();
        assertThat(marcado.servico()).isEqualTo("Barba");
        assertThat(marcado.profissional()).isEqualTo("Beto");
        // Depois de marcar não há escolha em andamento para trocar.
        assertThat(texto(caio.tocaNoId("dia:2026-03-05"))).contains(MENU);
    }

    @Test
    void horarioDeListaDeOutraCombinacaoNaoMarcaNada() {
        irAte("ESCOLHENDO_HORARIO");
        String corteComAna = caio.opcoesNaTela().getFirst().id();

        caio.tocaNoId("profissional:" + loja.beto());
        assertThat(texto(caio.tocaNoId(corteComAna))).as("ainda sem dia").contains("era de outra escolha", "Para qual dia?");
        caio.tocaNoId("servico:" + loja.barba());
        caio.toca("Ana", "ter, 03/03");
        assertThat(texto(caio.tocaNoId(corteComAna))).contains("era de outra escolha", "Horários livres em *ter, 03/03*");
        assertThat(agendamentos()).isEmpty();

        // Nem quando o que mudou foi estar remarcando: marcaria um segundo horário.
        long id = agendar(loja, clienteId(), loja.corte(), loja.ana(), marco(4, 10, 0)).id();
        caio.tocaNoId("remarcar:" + id);
        assertThat(texto(caio.tocaNoId(corteComAna))).contains("era de outra escolha");
        assertThat(unicoAgendamento().inicio()).isEqualTo(marco(4, 10, 0));
    }

    @Test
    void horarioDaMesmaCombinacaoEmOutroDiaMarcaODiaTocado() {
        irAte("ESCOLHENDO_HORARIO");
        String tercaAsNove = caio.opcoesNaTela().getFirst().id();
        caio.toca("Escolher outro dia", "qui, 05/03");

        assertThat(texto(caio.tocaNoId(tercaAsNove))).contains("terça, 03/03, às 09:00");
        assertThat(unicoAgendamento().inicio()).isEqualTo(marco(3, 9, 0));
    }

    @Test
    void remarcarComProfissionalDesativadoOfereceOsOutros() {
        caio.digita("oi");
        long id = agendar(loja, clienteId(), loja.corte(), loja.ana(), marco(3, 10, 0)).id();
        executarEm(loja, () -> catalogo.alterarProfissional(loja.ana(), "Ana", false));

        assertThat(texto(caio.tocaNoId("remarcar:" + id))).contains("não tem horário livre", "Com quem você prefere?");
        assertThat(caio.titulosNaTela()).containsExactly("Qualquer um", "Beto");
        caio.toca("Beto", "qua, 04/03");
        assertThat(texto(caio.toca("09:00"))).contains("Mudei para");
        assertThat(unicoAgendamento().id()).as("move o mesmo horário, não cria outro").isEqualTo(id);
        assertThat(unicoAgendamento().profissional()).isEqualTo("Beto");
    }

    @Test
    void profissionalLotadoOfereceOsOutros() {
        executarEm(loja, () -> agenda.bloquear(loja.ana(), marco(2, 8, 0), marco(2, 8, 0).plus(Duration.ofDays(60)), "Férias"));
        caio.tocaNoId("menu:agendar");
        caio.toca("Corte");
        assertThat(texto(caio.toca("Ana"))).contains("não tem horário livre", "Com quem você prefere?");
        caio.toca("Beto");
        assertThat(estado()).isEqualTo("ESCOLHENDO_DIA");
    }

    @Test
    void servicoComNomeCompridoPodeSerDigitadoInteiro() {
        executarEm(loja, () -> catalogo.criarServico("Corte masculino com barba completa", 30, BigDecimal.TEN));
        caio.tocaNoId("menu:agendar");
        assertThat(caio.titulosNaTela()).contains("Corte masculino com bar…");

        assertThat(texto(caio.digita("corte masculino com barba completa"))).contains("Com quem você prefere?");
    }

    /** Os dois títulos ficam iguais depois do corte em 24 caracteres. */
    @Test
    void nomeCompridoDigitadoNaoEscolheOutroServicoComOMesmoComeco() {
        executarEm(loja, () -> {
            catalogo.criarServico("Corte + Barba + Sobrancelha", 30, new BigDecimal("60.00"));
            catalogo.criarServico("Corte + Barba + Sobrancelha + Hidratação", 30, new BigDecimal("90.00"));
        });
        caio.tocaNoId("menu:agendar");
        caio.digita("Corte + Barba + Sobrancelha + Hidratação");

        long maisBarato = em(loja, catalogo::servicosAtivos).get(2).getId();
        assertThat(jdbc.queryForObject("SELECT contexto_json->>'servicoId' FROM conversa WHERE cliente_id = ?",
                String.class, clienteId())).isNotEqualTo("" + maisBarato);
    }

    @ParameterizedTest
    @CsvSource({"agendar, Qual serviço você quer fazer?", "Marcar horário, Qual serviço você quer fazer?",
            "meus horários, Estes são os seus horários", "Cancelar, Estes são os seus horários",
            "REMARCAR!, Estes são os seus horários"})
    void comandosDigitadosFuncionamEmQualquerEtapa(String digitado, String resposta) {
        irAte("ESCOLHENDO_DIA");
        agendar(loja, clienteId(), loja.corte(), loja.beto(), marco(4, 10, 0));

        assertThat(texto(caio.digita(digitado))).contains(resposta);
        assertThat(agendamentos()).as("digitar 'cancelar' não cancela sozinho").hasSize(1);
    }

    @Test
    void confirmacaoSaiMesmoComAFilaDeMensagensOcupada() throws Exception {
        caio.digita("oi");
        var liberar = new CountDownLatch(1);
        try {
            for (int i = 0; i < executorMensagens.getMaxPoolSize(); i++) {
                executorMensagens.execute(() -> esperar(liberar));
            }
            executarEm(loja, () -> agenda.agendar(clienteId(), loja.corte(), loja.ana(), marco(3, 10, 0)));
            await().atMost(Duration.ofSeconds(5))
                    .untilAsserted(() -> assertThat(texto(caio.recebidas())).contains("Marcado:"));
        } finally {
            liberar.countDown();
        }
    }

    private static void esperar(CountDownLatch liberar) {
        try {
            liberar.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void comUmSoProfissionalNaoPerguntaComQuem() {
        executarEm(loja, () -> catalogo.alterarProfissional(loja.beto(), "Beto", false));
        caio.tocaNoId("menu:agendar");
        assertThat(texto(caio.toca("Corte"))).contains("Para qual dia?");
    }

    @Test
    void semProfissionalOuSemHorarioVoltaAoMenuComExplicacao() {
        executarEm(loja, () -> agenda.bloquear(null, marco(1, 0, 0), marco(1, 0, 0).plus(Duration.ofDays(60)), "Reforma"));
        caio.tocaNoId("menu:agendar");
        caio.toca("Corte");
        assertThat(texto(caio.toca("Qualquer um"))).contains("Não há horários livres");
        assertThat(caio.titulosNaTela()).contains("Falar com atendente");
    }

    @Test
    void cancelamentoPelaBarbeariaUsaTemplateForaDaJanelaDe24Horas() {
        caio.digita("oi");
        long dentro = agendar(loja, clienteId(), loja.corte(), loja.ana(), marco(5, 10, 0)).id();
        long fora = agendar(loja, clienteId(), loja.corte(), loja.ana(), marco(5, 11, 0)).id();

        executarEm(loja, () -> agenda.cancelarPelaBarbearia(dentro));
        aguardarProcessamento();
        assertThat(caio.recebidas().getLast()).isInstanceOf(Botoes.class);
        assertThat(caio.recebidas().getLast().resumo()).contains("cancelado pela barbearia");

        relogio.avancar(Duration.ofHours(25));
        executarEm(loja, () -> agenda.cancelarPelaBarbearia(fora));
        aguardarProcessamento();
        assertThat(caio.recebidas().getLast()).isInstanceOfSatisfying(Template.class, t -> {
            assertThat(t.nome()).isEqualTo("agendamento_cancelado");
            assertThat(t.parametros()).containsExactly("Caio", loja.nome(), "quinta, 05/03, às 11:00");
        });
    }

    /** Leva a conversa até a etapa, escolhendo corte com a Ana na terça. */
    private void irAte(String etapa) {
        caio.digita("oi");
        var toques = List.of("Agendar horário", "Corte", "Ana", "ter, 03/03");
        for (int i = 0; i < toques.size() && !estado().equals(etapa); i++) {
            caio.toca(toques.get(i));
        }
        assertThat(estado()).isEqualTo(etapa);
    }

    private long clienteId() {
        return jdbc.queryForObject("SELECT id FROM cliente WHERE telefone = ?", Long.class, caio.telefone());
    }

    private String estado() {
        return jdbc.queryForObject("SELECT estado_atual FROM conversa WHERE cliente_id = ?", String.class, clienteId());
    }

    private Boolean consentimento() {
        return jdbc.queryForObject("SELECT consentimento_mensagens FROM cliente WHERE id = ?", Boolean.class, clienteId());
    }

    private List<AgendamentoView> agendamentosDe(long cliente) {
        return em(loja, () -> consulta.futurosDoCliente(cliente));
    }

    private List<AgendamentoView> agendamentos() {
        return agendamentosDe(clienteId());
    }

    private AgendamentoView unicoAgendamento() {
        assertThat(agendamentos()).hasSize(1);
        return agendamentos().getFirst();
    }
}
