package com.henrique.barbearia.painel;

import static org.assertj.core.api.Assertions.assertThat;

import com.henrique.barbearia.agenda.AvisosService;
import com.henrique.barbearia.core.usuario.UsuarioRepository;
import com.henrique.barbearia.core.usuario.UsuarioService;
import com.henrique.barbearia.mensageria.envio.MensagemSaida;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Template;
import com.henrique.barbearia.suporte.BaseDeIntegracao;
import com.henrique.barbearia.suporte.Loja;
import com.henrique.barbearia.suporte.Navegador;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionOperations;

/** O sino do painel e o aviso opcional no WhatsApp do dono. */
class AvisosTest extends BaseDeIntegracao {

    private static final String PONTO = "class=\"ponto\"";
    private static final String TELEFONE_DO_DONO = "5511919904130";

    @Autowired AvisosService avisos;
    @Autowired UsuarioService usuarioService;
    @Autowired UsuarioRepository usuarios;
    @Autowired TransactionOperations transacao;
    private Loja loja;
    private Navegador dono;

    @BeforeEach
    void entrar() throws Exception {
        loja = criarLoja();
        dono = novoNavegador().entrar(loja.dono().getEmail(), SENHA);
    }

    @Test
    void sinoContaOQueOsClientesFizeramAteSerAberto() throws Exception {
        assertThat(dono.abrir("/painel").getContentAsString()).doesNotContain(PONTO);
        assertThat(dono.texto("/painel/avisos")).contains("Quando um cliente marcar");

        relogio.avancar(Duration.ofMinutes(1));
        long caio = criarCliente(loja, "Caio");
        long id = agendar(loja, caio, loja.corte(), loja.ana(), marco(4, 10, 0)).id();
        long doDavi = agendar(loja, criarCliente(loja, "Davi"), loja.barba(), loja.beto(), marco(4, 14, 0)).id();
        assertThat(dono.abrir("/painel/avisos/sino").getContentAsString()).contains(PONTO, "Avisos: 2 da agenda");
        assertThat(dono.texto("/painel/conversas")).contains("Agenda (2)");

        assertThat(dono.texto("/painel/avisos")).containsSubsequence("Davi marcou qua, 04/03 às 14:00", "Barba com Beto", "Novo",
                "Caio marcou qua, 04/03 às 10:00", "Corte com Ana", "Novo");
        assertThat(dono.abrir("/painel").getContentAsString()).as("já viu").doesNotContain(PONTO);
        assertThat(dono.texto("/painel/avisos")).contains("Caio").doesNotContain("Novo");

        relogio.avancar(Duration.ofMinutes(1));
        executarEm(loja, () -> {
            agenda.remarcar(id, caio, loja.ana(), marco(5, 9, 0));
            agenda.cancelarPeloCliente(id, caio);
            agenda.cancelarPelaBarbearia(doDavi); // o próprio dono: não é novidade
        });
        assertThat(dono.abrir("/painel").getContentAsString()).contains("Avisos: 2 da agenda");
        assertThat(dono.texto("/painel/avisos")).containsSubsequence("Caio cancelou qui, 05/03 às 09:00", "Novo",
                "Caio mudou para qui, 05/03 às 09:00", "Novo", "Caio marcou qua, 04/03 às 10:00")
                .doesNotContain("Davi cancelou");
    }

    @Test
    void barbeiroVeSoOsPropriosAvisosEAMarcaDeVistoEDeCadaUm() throws Exception {
        dono.abrir("/painel");
        dono.enviar("/painel/profissionais/" + loja.ana() + "/acesso", "email", "ana" + loja.id() + "@teste.local", "senha", "tesoura-1");
        var ana = novoNavegador().entrar("ana" + loja.id() + "@teste.local", "tesoura-1");
        relogio.avancar(Duration.ofMinutes(1));
        agendar(loja, criarCliente(loja, "Caio"), loja.corte(), loja.ana(), marco(4, 10, 0));
        agendar(loja, criarCliente(loja, "Davi"), loja.corte(), loja.beto(), marco(4, 10, 0));

        assertThat(ana.abrir("/painel").getContentAsString()).contains("Avisos: 1 da agenda");
        assertThat(ana.texto("/painel/avisos")).contains("Caio").doesNotContain("Davi");
        assertThat(ana.abrir("/painel").getContentAsString()).doesNotContain(PONTO);
        assertThat(dono.abrir("/painel").getContentAsString()).contains("Avisos: 2 da agenda");
        assertThat(novoNavegador().entrar(criarLoja().dono().getEmail(), SENHA).texto("/painel/avisos")).doesNotContain("Caio", "Davi");
    }

    @Test
    void quemPerdeOHorarioNaRemarcacaoTambemFicaSabendoEOAvisoAntigoNaoMuda() throws Exception {
        relogio.avancar(Duration.ofMinutes(1));
        long caio = criarCliente(loja, "Caio");
        long id = agendar(loja, caio, loja.corte(), loja.ana(), marco(4, 10, 0)).id();
        executarEm(loja, () -> agenda.remarcar(id, caio, loja.beto(), marco(5, 9, 0)));

        assertThat(dono.texto("/painel/avisos")).containsSubsequence("Caio mudou para qui, 05/03 às 09:00", "Corte com Beto",
                "Caio marcou qua, 04/03 às 10:00", "Corte com Ana");
        assertThat(em(loja, () -> avisos.recentes(loja.ana()))).extracting(a -> a.tipo().name())
                .containsExactly("REMARCADO", "MARCADO_PELO_CLIENTE");
        assertThat(em(loja, () -> avisos.recentes(loja.beto()))).extracting(a -> a.tipo().name()).containsExactly("REMARCADO");
    }

    /** Regravar o usuário inteiro traria a senha antiga de volta. */
    @Test
    void abrirOSinoNaoDesfazTrocaDeSenhaFeitaAoMesmoTempo() {
        long usuario = loja.dono().getId();
        executarEm(loja, () -> transacao.executeWithoutResult(t -> {
            usuarios.findById(usuario); // o sino já leu o usuário
            CompletableFuture.runAsync(() -> executarEm(loja, () -> usuarioService.trocarSenha(usuario, SENHA, "nova-senha-1"))).join();
            avisos.marcarComoVistos(usuario);
        }));
        assertThat(usuarioService.autenticar(loja.dono().getEmail(), "nova-senha-1")).isPresent();
    }

    @Test
    void clienteEsperandoRespostaLevaDiretoAsConversas() throws Exception {
        novoContato(loja, "Caio").digita("atendente");
        assertThat(dono.abrir("/painel/avisos/sino").getContentAsString())
                .contains(PONTO, "1 esperando resposta", "href=\"/painel/conversas\"");
        assertThat(dono.texto("/painel/avisos")).contains("Conversas (1)");
    }

    @Test
    void avisoNoWhatsappDoDonoSoSeEleLigar() throws Exception {
        ajustar(TELEFONE_DO_DONO, false);
        long caio = criarCliente(loja, "Caio");
        long id = agendar(loja, caio, loja.corte(), loja.ana(), marco(4, 10, 0)).id();
        assertThat(provedor.recebidasPor(loja, TELEFONE_DO_DONO)).isEmpty();

        ajustar("", true);
        assertThat(dono.texto("/painel/ajustes")).contains("Informe o seu WhatsApp");
        ajustar(TELEFONE_DO_DONO, true);
        assertThat(dono.abrir("/painel/ajustes").getContentAsString()).containsPattern("name=\"avisarAgenda\" value=\"true\" checked");
        executarEm(loja, () -> agenda.remarcar(id, caio, loja.beto(), marco(5, 9, 0)));
        aguardarProcessamento();
        executarEm(loja, () -> agenda.cancelarPeloCliente(id, caio));
        aguardarProcessamento();
        executarEm(loja, () -> agenda.encaixar(caio, loja.corte(), loja.ana(), marco(6, 9, 0))); // feito pelo dono
        aguardarProcessamento();

        assertThat(provedor.recebidasPor(loja, TELEFONE_DO_DONO)).allMatch(m -> ((Template) m).nome().equals("aviso_agenda"))
                .extracting(MensagemSaida::resumo).satisfiesExactly(
                        m -> assertThat(m).contains("Caio mudou para o horário de quinta, 05/03, às 09:00. Serviço: Corte, com Beto."),
                        m -> assertThat(m).contains("Caio cancelou o horário de quinta, 05/03, às 09:00"));
    }

    private void ajustar(String telefone, boolean avisar) throws Exception {
        dono.abrir("/painel/ajustes");
        dono.enviar("/painel/ajustes/geral", "nome", loja.nome(), "endereco", "Rua 1", "telefoneAvisos", telefone,
                "avisarAgenda", "" + avisar, "passoAgendaMin", "30", "diasReativacao", "30", "horasPausaHumano", "12");
    }
}
