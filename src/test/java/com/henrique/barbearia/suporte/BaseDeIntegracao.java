package com.henrique.barbearia.suporte;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.henrique.barbearia.agenda.AgendaService;
import com.henrique.barbearia.agenda.AgendamentoView;
import com.henrique.barbearia.agenda.ConsultaAgendaService;
import com.henrique.barbearia.agenda.Profissional;
import com.henrique.barbearia.agenda.ProfissionalRepository;
import com.henrique.barbearia.agenda.Servico;
import com.henrique.barbearia.agenda.ServicoRepository;
import com.henrique.barbearia.core.barbearia.Barbearia;
import com.henrique.barbearia.core.barbearia.BarbeariaRepository;
import com.henrique.barbearia.core.barbearia.HorarioFuncionamento;
import com.henrique.barbearia.core.barbearia.HorarioFuncionamentoRepository;
import com.henrique.barbearia.core.cliente.ClienteService;
import com.henrique.barbearia.core.seguranca.TokenService;
import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.core.usuario.Papel;
import com.henrique.barbearia.core.usuario.Usuario;
import com.henrique.barbearia.core.usuario.UsuarioRepository;
import com.henrique.barbearia.mensageria.fluxo.ProcessadorMensagens;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Um só contexto Spring e um só PostgreSQL para toda a suíte. Cada teste cria a própria barbearia, então
 * nada precisa ser apagado entre um e outro.
 */
@SpringBootTest(properties = {
        "app.agendador.ativo=false",
        "app.url-publica=https://agenda.teste.local/",
        "app.email.remetente=painel@teste.local",
        "spring.mail.host=smtp.teste.local",
        "app.contato-privacidade=(11) 90000-1234",
        "app.seguranca.jwt-segredo=" + BaseDeIntegracao.JWT_SEGREDO,
        "app.whatsapp.provedor=falso",
        "app.whatsapp.token=token-de-teste",
        "app.whatsapp.app-secret=" + BaseDeIntegracao.APP_SECRET,
        "app.whatsapp.token-verificacao=" + BaseDeIntegracao.TOKEN_VERIFICACAO
})
@AutoConfigureMockMvc
@Import(ConfiguracaoDeTeste.class)
public abstract class BaseDeIntegracao {

    protected static final String JWT_SEGREDO = "segredo-usado-somente-nos-testes-0123456789";
    protected static final String APP_SECRET = "app-secret-de-teste";
    protected static final String TOKEN_VERIFICACAO = "verificacao-de-teste";
    protected static final String SENHA = "senha-de-teste";

    private static final String SENHA_HASH = new BCryptPasswordEncoder(4).encode(SENHA);
    private static final AtomicInteger SEQUENCIA = new AtomicInteger();
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void banco(DynamicPropertyRegistry propriedades) {
        propriedades.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        propriedades.add("spring.datasource.username", POSTGRES::getUsername);
        propriedades.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired protected RelogioDeTeste relogio;
    @Autowired protected ProvedorFalso provedor;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected MockMvc mvc;
    @Autowired protected AgendaService agenda;
    @Autowired protected ConsultaAgendaService consulta;
    @Autowired protected ClienteService clientes;
    @Autowired protected TokenService tokens;
    @Autowired private ProcessadorMensagens processador;
    @Autowired private BarbeariaRepository barbearias;
    @Autowired private HorarioFuncionamentoRepository horarios;
    @Autowired private ServicoRepository servicos;
    @Autowired private ProfissionalRepository profissionais;
    @Autowired private UsuarioRepository usuarios;

    @BeforeEach
    void prepararAmbiente() {
        aguardarProcessamento();
        relogio.irPara(RelogioDeTeste.INICIO);
        provedor.limpar();
    }

    @AfterEach
    void conferirLimitesDaMeta() {
        aguardarProcessamento();
        assertThat(provedor.violacoes()).as("mensagens que a Meta recusaria").isEmpty();
    }

    /** Espera terminar tudo que foi para a fila de mensagens. */
    protected static void aguardarProcessamento() {
        await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(5))
                .until(() -> ConfiguracaoDeTeste.TAREFAS_PENDENTES.get() == 0);
    }

    protected Loja criarLoja() {
        int n = SEQUENCIA.incrementAndGet();
        String nome = "Barbearia " + n;
        String numero = "numero-" + n;
        long id = barbearias.save(new Barbearia(nome, "551130000000", numero, "Rua " + n, null)).getId();
        return em(id, () -> {
            for (var dia : DayOfWeek.values()) {
                if (dia != DayOfWeek.SUNDAY) {
                    horarios.save(new HorarioFuncionamento(dia, LocalTime.of(9, 0), LocalTime.of(18, 0),
                            LocalTime.of(12, 0), LocalTime.of(13, 0)));
                }
            }
            return new Loja(id, nome, numero,
                    servicos.save(new Servico("Corte", 30, new BigDecimal("35.00"))).getId(),
                    servicos.save(new Servico("Barba", 60, new BigDecimal("25.00"))).getId(),
                    profissionais.save(new Profissional("Ana")).getId(),
                    profissionais.save(new Profissional("Beto")).getId(),
                    usuarios.save(new Usuario("Dono " + n, "dono" + n + "@teste.local", SENHA_HASH, Papel.DONO,
                            relogio.instant())),
                    usuarios.save(new Usuario("Barbeiro " + n, "barbeiro" + n + "@teste.local", SENHA_HASH,
                            Papel.PROFISSIONAL, relogio.instant())));
        });
    }

    /** Cliente cadastrado, sem conversa no WhatsApp. */
    protected long criarCliente(Loja loja, String nome) {
        return em(loja, () -> clientes.obterOuCriar(novoTelefone(), null, nome)).getId();
    }

    /** Cliente que conversa com o robô. */
    protected ClienteWhatsApp novoContato(Loja loja, String nome) {
        return new ClienteWhatsApp(loja, novoTelefone(), nome, processador, provedor);
    }

    protected static String novoTelefone() {
        return "55119%08d".formatted(SEQUENCIA.incrementAndGet());
    }

    protected Navegador novoNavegador() {
        return new Navegador(mvc, "10.0.%d.%d".formatted(SEQUENCIA.incrementAndGet() / 250, SEQUENCIA.get() % 250));
    }

    protected static <T> T em(Loja loja, Supplier<T> acao) {
        return em(loja.id(), acao);
    }

    protected static void executarEm(Loja loja, Runnable acao) {
        TenantContext.executarComo(loja.id(), acao);
    }

    private static <T> T em(long barbeariaId, Supplier<T> acao) {
        return TenantContext.executarComo(barbeariaId, acao);
    }

    /** Marca direto na agenda e espera o aviso ao cliente sair. */
    protected AgendamentoView agendar(Loja loja, long clienteId, long servicoId, Long profissionalId, Instant inicio) {
        var agendamento = em(loja, () -> agenda.agendar(clienteId, servicoId, profissionalId, inicio));
        aguardarProcessamento();
        return agendamento;
    }

    protected AgendamentoView agendamento(Loja loja, long id) {
        return em(loja, () -> consulta.buscar(id)).orElseThrow();
    }

    /** Instante em março de 2026, no fuso da barbearia. O dia 2 é segunda-feira. */
    protected static Instant marco(int dia, int hora, int minuto) {
        return LocalDateTime.of(2026, 3, dia, hora, minuto).atZone(RelogioDeTeste.FUSO).toInstant();
    }
}
