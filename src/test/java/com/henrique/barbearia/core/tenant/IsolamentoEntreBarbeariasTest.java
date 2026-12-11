package com.henrique.barbearia.core.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.henrique.barbearia.agenda.AgendamentoView;
import com.henrique.barbearia.agenda.CatalogoService;
import com.henrique.barbearia.agenda.ExpedienteService;
import com.henrique.barbearia.agenda.HorarioIndisponivelException;
import com.henrique.barbearia.agenda.StatusAgendamento;
import com.henrique.barbearia.core.barbearia.BarbeariaService.DiaDeFuncionamento;
import com.henrique.barbearia.mensageria.conversa.ConversaService;
import com.henrique.barbearia.shared.NaoEncontradoException;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import com.henrique.barbearia.suporte.BaseDeIntegracao;
import com.henrique.barbearia.suporte.Loja;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** A barbearia A nunca vê nem altera nada da B. */
class IsolamentoEntreBarbeariasTest extends BaseDeIntegracao {

    @Autowired EntityManager em;
    @Autowired CatalogoService catalogo;
    @Autowired ConversaService conversas;
    @Autowired ExpedienteService expedientes;

    private Loja a;
    private Loja b;
    private AgendamentoView agendamentoB;
    private long bloqueioB;
    private long conversaB;

    @BeforeEach
    void criarDuasBarbeariasComDados() {
        a = criarLoja();
        b = criarLoja();
        preencher(a, "Cliente da A");
        agendamentoB = preencher(b, "Cliente da B");
        bloqueioB = id("bloqueio_agenda", b);
        conversaB = id("conversa", b);
    }

    /** Percorre o metamodelo: uma entidade nova sem o filtro faz este teste falhar. */
    @Test
    void todaEntidadeDeNegocioSoApareceParaAPropriaBarbearia() {
        var entidades = em.getMetamodel().getEntities().stream().map(e -> e.getJavaType())
                .filter(EntidadeDoTenant.class::isAssignableFrom).toList();
        assertThat(entidades).hasSizeGreaterThanOrEqualTo(8);

        for (var tipo : entidades) {
            var daB = em(b, () -> listar(tipo));
            assertThat(daB).as("%s da B", tipo.getSimpleName()).isNotEmpty()
                    .allMatch(e -> e.getBarbeariaId().equals(b.id()));
            assertThat(em(a, () -> listar(tipo))).as("%s da A", tipo.getSimpleName()).isNotEmpty()
                    .allMatch(e -> e.getBarbeariaId().equals(a.id()));
            assertThat(em(a, () -> em.find(tipo, daB.getFirst().getId()))).as("%s da B por id", tipo.getSimpleName()).isNull();
            assertThat(em(b, () -> em.find(tipo, daB.getFirst().getId()))).isNotNull();

            assertThat(listar(tipo)).as("%s sem barbearia no contexto", tipo.getSimpleName()).isEmpty();
            assertThat(em.find(tipo, daB.getFirst().getId())).isNull();
        }
    }

    @Test
    void idsDeOutraBarbeariaSaoTratadosComoInexistentes() {
        long clienteA = id("cliente", a);
        long clienteB = agendamentoB.clienteId();

        naoEncontrado(() -> agenda.remarcar(agendamentoB.id(), clienteB, null, marco(4, 10, 0)));
        naoEncontrado(() -> agenda.cancelarPeloCliente(agendamentoB.id(), clienteB));
        naoEncontrado(() -> agenda.cancelarPelaBarbearia(agendamentoB.id()));
        naoEncontrado(() -> agenda.remarcarPelaBarbearia(agendamentoB.id(), a.ana(), marco(4, 10, 0)));
        naoEncontrado(() -> agenda.encerrar(agendamentoB.id(), StatusAgendamento.CONCLUIDO));
        naoEncontrado(() -> agenda.desbloquear(bloqueioB));
        naoEncontrado(() -> agenda.agendar(clienteB, a.corte(), a.ana(), marco(4, 10, 0)));
        naoEncontrado(() -> clientes.anonimizar(clienteB));
        naoEncontrado(() -> catalogo.alterarServico(b.corte(), "X", 30, BigDecimal.ONE, true));
        naoEncontrado(() -> catalogo.alterarProfissional(b.ana(), "X", true));
        naoEncontrado(() -> conversas.pausar(conversaB));
        naoEncontrado(() -> catalogo.profissional(b.ana()));
        naoEncontrado(() -> catalogo.definirServicosDoProfissional(b.ana(), Set.of(a.corte())));
        naoEncontrado(() -> expedientes.alterar(b.beto(), false, List.of()));
        assertThatThrownBy(() -> agendar(a, clienteA, b.corte(), a.ana(), marco(4, 10, 0)))
                .isInstanceOf(RegraDeNegocioException.class);
        assertThatThrownBy(() -> agendar(a, clienteA, a.corte(), b.ana(), marco(4, 10, 0)))
                .isInstanceOf(HorarioIndisponivelException.class);

        assertThat(agendamento(b, agendamentoB.id())).isEqualTo(agendamentoB);
    }

    @Test
    void apiUsaABarbeariaDoTokenEIgnoraParametro() throws Exception {
        String token = "Bearer " + tokens.gerar(a.dono());

        mvc.perform(get("/api/agendamentos").param("dia", "2026-03-03").param("barbeariaId", "" + b.id())
                        .header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].cliente").value("Cliente da A"));
        mvc.perform(get("/api/horarios-livres").param("dia", "2026-03-04").param("servicoId", "" + b.corte())
                        .header("Authorization", token))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/horarios-livres").param("dia", "2026-03-04").param("servicoId", "" + a.corte())
                        .param("profissionalId", "" + b.ana()).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
    }

    @Test
    void painelNaoMostraNemAlteraDadosDeOutraBarbearia() throws Exception {
        var navegador = novoNavegador().entrar(a.dono().getEmail(), SENHA);

        for (String pagina : List.of("/painel/agenda?dia=2026-03-03", "/painel/clientes",
                "/painel/conversas")) {
            assertThat(navegador.abrir(pagina).getContentAsString()).as(pagina)
                    .contains("Cliente da A").doesNotContain("Cliente da B");
        }
        assertThat(navegador.abrir("/painel/conversas/" + conversaB).getRedirectedUrl()).isEqualTo("/painel");
        for (String pagina : List.of("/painel/clientes/" + agendamentoB.clienteId(), "/painel/agendamentos/" + agendamentoB.id(),
                "/painel/bloqueios/" + bloqueioB, "/painel/encaixe?cliente=" + agendamentoB.clienteId())) {
            assertThat(navegador.abrir(pagina).getRedirectedUrl()).as(pagina).isEqualTo("/painel");
        }
        assertThat(navegador.abrir("/painel/encaixe/clientes?nome=Cliente").getContentAsString())
                .contains("Cliente da A").doesNotContain("Cliente da B");

        navegador.abrir("/painel");
        navegador.enviarHtmx("/painel/agendamentos/" + agendamentoB.id() + "/cancelar", "dia", "2026-03-03");
        navegador.enviarHtmx("/painel/bloqueios/" + bloqueioB + "/remover", "dia", "2026-03-03");
        navegador.enviar("/painel/clientes/" + agendamentoB.clienteId() + "/anonimizar");
        navegador.enviar("/painel/clientes/" + agendamentoB.clienteId() + "/preferencias", "preferencias", "invasão");
        navegador.enviar("/painel/clientes/" + agendamentoB.clienteId() + "/convidar");
        navegador.enviar("/painel/encaixe", "clienteId", "" + agendamentoB.clienteId(), "servicoId", "" + a.corte(),
                "profissionalId", "" + a.ana(), "dia", "2026-03-04", "hora", "10:00");
        navegador.enviar("/painel/encaixe", "nome", "Invasor", "servicoId", "" + a.corte(),
                "profissionalId", "" + b.ana(), "dia", "2026-03-04", "hora", "10:00");
        navegador.enviar("/painel/conversas/" + conversaB + "/responder", "texto", "invasão");
        navegador.enviar("/painel/servicos/" + b.corte(), "nome", "Invadido", "duracaoMin", "30", "preco", "1");
        relogio.irPara(LocalDateTime.of(2026, 3, 3, 10, 30)); // a partir daqui o atendimento já começou
        navegador = novoNavegador().entrar(a.dono().getEmail(), SENHA);
        navegador.enviarHtmx("/painel/agendamentos/" + agendamentoB.id() + "/concluir", "dia", "2026-03-03");

        assertThat(agendamento(b, agendamentoB.id())).isEqualTo(agendamentoB);
        assertThat(em(b, () -> clientes.buscarPorId(agendamentoB.clienteId())).getPreferencias()).isNull();
        assertThat(em(a, () -> consulta.agendamentos(LocalDate.of(2026, 3, 4), LocalDate.of(2026, 3, 5)))).isEmpty();
        assertThat(em(a, () -> clientes.buscar("Invasor"))).as("cadastro desfeito junto com o horário").isEmpty();
        assertThat(id("bloqueio_agenda", b)).isEqualTo(bloqueioB);
        assertThat(em(b, () -> conversas.buscar(conversaB)).pausada()).isFalse();
        assertThat(em(b, catalogo::servicos)).extracting("nome").containsExactlyInAnyOrder("Corte", "Barba");
    }

    @Test
    void mesmoTelefoneEUmClienteDiferenteEmCadaBarbearia() {
        String telefone = novoTelefone();
        var naA = em(a, () -> clientes.obterOuCriar(telefone, null, "Nome na A"));
        var naB = em(b, () -> clientes.obterOuCriar(telefone, null, "Nome na B"));

        assertThat(naA.getId()).isNotEqualTo(naB.getId());
        assertThat(em(a, () -> clientes.buscar(telefone))).extracting("nome").containsExactly("Nome na A");
    }

    /** Cliente com conversa, um horário na terça às 10h e um bloqueio na quinta. */
    private AgendamentoView preencher(Loja loja, String nomeDoCliente) {
        var contato = novoContato(loja, nomeDoCliente);
        contato.digita("oi");
        var agendamento = agendar(loja, id("cliente", loja), loja.corte(), loja.ana(), marco(3, 10, 0));
        executarEm(loja, () -> agenda.bloquear(loja.ana(), marco(5, 9, 0), marco(5, 12, 0), "Folga"));
        executarEm(loja, () -> expedientes.alterar(loja.beto(), true, List.of(
                new DiaDeFuncionamento(DayOfWeek.MONDAY, true, LocalTime.of(9, 0), LocalTime.of(12, 0), null, null))));
        executarEm(loja, () -> catalogo.definirServicosDoProfissional(loja.beto(), Set.of(loja.corte())));
        executarEm(loja, () -> agenda.registrarLembreteEnviado(agendamento.id()));
        aguardarProcessamento();
        return agendamento;
    }

    private long id(String tabela, Loja loja) {
        return jdbc.queryForObject("SELECT min(id) FROM " + tabela + " WHERE barbearia_id = ?", Long.class, loja.id());
    }

    @SuppressWarnings("unchecked")
    private List<EntidadeDoTenant> listar(Class<?> tipo) {
        return (List<EntidadeDoTenant>) em.createQuery("select e from " + tipo.getSimpleName() + " e", tipo).getResultList();
    }

    private void naoEncontrado(ThrowingCallable acao) {
        assertThatThrownBy(() -> executarEm(a, () -> {
            try {
                acao.call();
            } catch (RuntimeException e) {
                throw e;
            } catch (Throwable e) {
                throw new AssertionError(e);
            }
        })).isInstanceOf(NaoEncontradoException.class);
    }
}
