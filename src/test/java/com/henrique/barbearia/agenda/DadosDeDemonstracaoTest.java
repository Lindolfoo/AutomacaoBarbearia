package com.henrique.barbearia.agenda;

import static org.assertj.core.api.Assertions.assertThat;

import com.henrique.barbearia.core.barbearia.BarbeariaRepository;
import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.suporte.BaseDeIntegracao;
import com.henrique.barbearia.suporte.Loja;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionOperations;

/**
 * A loja de teste abre de segunda a sábado, das 9h às 18h, com almoço das 12h às 13h. O relógio está na segunda,
 * 2 de março de 2026, às 8h.
 */
class DadosDeDemonstracaoTest extends BaseDeIntegracao {

    private static final String DA_DEMONSTRACAO = """
            FROM agendamento a JOIN cliente c ON c.id = a.cliente_id
            WHERE a.barbearia_id = ? AND c.telefone LIKE '551198888%'
            """;
    private static final String HORA_LOCAL = "(a.%s AT TIME ZONE 'America/Sao_Paulo')";

    @Autowired BarbeariaRepository barbeariasPorNumero;
    @Autowired BarbeariaService barbearias;
    @Autowired CatalogoService catalogo;
    @Autowired ExpedienteService expedientes;
    @Autowired AgendamentoRepository agendamentos;
    @Autowired BloqueioAgendaRepository bloqueios;
    @Autowired EventoAgendaRepository historico;
    @Autowired TransactionOperations transacao;
    @Autowired Clock clock;

    private Loja loja;
    private DadosDeDemonstracao demonstracao;

    @BeforeEach
    void criarBarbearia() {
        loja = criarLoja();
        // O componente só existe no perfil dev; aqui ele é montado com os beans de verdade.
        demonstracao = new DadosDeDemonstracao(loja.numero(), barbeariasPorNumero, barbearias, clientes, catalogo,
                expedientes, agendamentos, bloqueios, historico, transacao, clock);
    }

    @Test
    void aoSubirPreencheABarbeariaDoPhoneNumberIdConfigurado() {
        demonstracao.aoSubir();

        assertThat(contar("SELECT count(*) FROM cliente WHERE barbearia_id = ? AND telefone LIKE '551198888%'"))
                .isEqualTo(DadosDeDemonstracao.FREQUENTES + DadosDeDemonstracao.SUMIDOS);
        assertThat(contar("SELECT count(*) " + DA_DEMONSTRACAO + " AND a.inicio < ?", agora())).isPositive();
        assertThat(contar("SELECT count(*) " + DA_DEMONSTRACAO + " AND a.inicio > ?", agora())).isPositive();
    }

    @Test
    void horariosRespeitamExpedienteAlmocoEDomingo() {
        em(loja, demonstracao::recriar);

        assertThat(contar("SELECT count(*) " + DA_DEMONSTRACAO + " AND ("
                + inicioLocal() + "::time < '09:00' OR " + fimLocal() + "::time > '18:00'"
                + " OR (" + inicioLocal() + "::time < '13:00' AND " + fimLocal() + "::time > '12:00')"
                + " OR extract(isodow FROM " + inicioLocal() + ") = 7)"))
                .as("agendamentos fora do expediente").isZero();
    }

    @Test
    void statusCombinaComOMomentoDoHorario() {
        em(loja, demonstracao::recriar);

        assertThat(contar("SELECT count(*) " + DA_DEMONSTRACAO
                + " AND a.fim <= ? AND a.status NOT IN ('CONCLUIDO', 'FALTOU', 'CANCELADO')", agora()))
                .as("passados sem baixa").isZero();
        assertThat(contar("SELECT count(*) " + DA_DEMONSTRACAO
                + " AND a.inicio > ? AND a.status NOT IN ('AGENDADO', 'CONFIRMADO', 'CANCELADO')", agora()))
                .as("futuros já encerrados").isZero();
        assertThat(contar("SELECT count(*) " + DA_DEMONSTRACAO + " AND a.status = 'CONCLUIDO'")).isPositive();
        assertThat(contar("SELECT count(*) " + DA_DEMONSTRACAO + " AND a.status = 'CONFIRMADO'")).isPositive();
    }

    @Test
    void sumidosSoTemVisitasAntigasEFrequentesSoRecentes() {
        em(loja, demonstracao::recriar);
        var umMesAtras = Timestamp.from(clock.instant().minus(Duration.ofDays(DadosDeDemonstracao.DIAS_DE_HISTORICO)));

        assertThat(contar("SELECT count(*) FROM cliente WHERE barbearia_id = ? AND telefone >= '5511988880061'"
                + " AND telefone LIKE '551198888%' AND (ultima_visita IS NULL OR ultima_visita >= ?)", umMesAtras))
                .as("sumidos com visita recente").isZero();
        assertThat(contar("SELECT count(*) " + DA_DEMONSTRACAO + " AND c.telefone < '5511988880061'"
                + " AND a.inicio < ?", umMesAtras))
                .as("frequentes com horário antigo").isZero();
        assertThat(jdbc.queryForObject("SELECT consentimento_mensagens FROM cliente WHERE barbearia_id = ?"
                + " AND telefone = '5511988880005'", Boolean.class, loja.id())).isFalse();
    }

    @Test
    void recriarNaoDuplicaEPreservaOQueNaoEDaDemonstracao() {
        long cliente = criarCliente(loja, "Cliente de verdade");
        var deVerdade = agendar(loja, cliente, loja.corte(), loja.ana(), marco(3, 10, 0));
        executarEm(loja, () -> agenda.bloquear(loja.beto(), marco(4, 9, 0), marco(4, 18, 0), "Curso"));

        em(loja, demonstracao::recriar);
        long primeiraVez = contar("SELECT count(*) " + DA_DEMONSTRACAO);
        var resumo = em(loja, demonstracao::recriar);

        assertThat(contar("SELECT count(*) FROM cliente WHERE barbearia_id = ? AND telefone LIKE '551198888%'"))
                .isEqualTo(resumo.clientes()).isEqualTo(72);
        assertThat(contar("SELECT count(*) " + DA_DEMONSTRACAO)).isEqualTo(primeiraVez).isEqualTo(resumo.agendamentos());
        assertThat(contar("SELECT count(*) FROM agendamento WHERE barbearia_id = ? AND id = ? AND status = 'AGENDADO'",
                deVerdade.id())).isOne();
        assertThat(contar("SELECT count(*) " + DA_DEMONSTRACAO + " AND a.profissional_id = ? AND a.status <> 'CANCELADO'"
                + " AND a.inicio < ? AND a.fim > ?", loja.ana(), Timestamp.from(marco(3, 10, 30)),
                Timestamp.from(marco(3, 10, 0)))).as("em cima do horário de verdade").isZero();
        assertThat(contar("SELECT count(*) " + DA_DEMONSTRACAO + " AND a.profissional_id = ?"
                + " AND a.inicio < ? AND a.fim > ?", loja.beto(), Timestamp.from(marco(4, 18, 0)),
                Timestamp.from(marco(4, 9, 0)))).as("durante o bloqueio").isZero();
    }

    @Test
    void lembretesQueJaDeveriamTerSaidoNaoFicamPendentes() {
        em(loja, demonstracao::recriar);

        assertThat(contar("SELECT count(*) " + DA_DEMONSTRACAO + " AND a.lembrete_enviado = false"
                + " AND a.lembrar_em <= ? AND a.inicio > ? AND a.status = 'AGENDADO'", agora(), agora()))
                .as("lembretes que o job mandaria agora").isZero();
        assertThat(contar("SELECT count(*) " + DA_DEMONSTRACAO + " AND a.lembrete_enviado = true")).isPositive();
    }

    @Test
    void recriarNaoDesfazOConsentimentoRespondidoPeloCliente() {
        em(loja, demonstracao::recriar);
        long id = contar("SELECT id FROM cliente WHERE barbearia_id = ? AND telefone = '5511988880001'");
        executarEm(loja, () -> clientes.registrarConsentimento(id, false));

        em(loja, demonstracao::recriar);

        assertThat(jdbc.queryForObject("SELECT consentimento_mensagens FROM cliente WHERE id = ?", Boolean.class, id))
                .isFalse();
    }

    @Test
    void ocupacaoDiminuiAoLongoDaSemanaQueVem() {
        assertThat(DadosDeDemonstracao.ocupacao(0)).isGreaterThan(DadosDeDemonstracao.ocupacao(1));
        assertThat(DadosDeDemonstracao.ocupacao(1)).isGreaterThan(DadosDeDemonstracao.ocupacao(DadosDeDemonstracao.DIAS_A_FRENTE));
        assertThat(DadosDeDemonstracao.ocupacao(DadosDeDemonstracao.DIAS_A_FRENTE)).isPositive();
        assertThat(DadosDeDemonstracao.ocupacao(-DadosDeDemonstracao.DIAS_DE_HISTORICO - 1))
                .isLessThan(DadosDeDemonstracao.ocupacao(-1));
    }

    private long contar(String sql, Object... parametros) {
        var todos = new Object[parametros.length + 1];
        todos[0] = loja.id();
        System.arraycopy(parametros, 0, todos, 1, parametros.length);
        return jdbc.queryForObject(sql, Long.class, todos);
    }

    private Timestamp agora() {
        return Timestamp.from(clock.instant());
    }

    private static String inicioLocal() {
        return HORA_LOCAL.formatted("inicio");
    }

    private static String fimLocal() {
        return HORA_LOCAL.formatted("fim");
    }
}
