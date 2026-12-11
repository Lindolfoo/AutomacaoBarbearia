package com.henrique.barbearia.agenda;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class CalculadoraDisponibilidadeTest {

    private static final Duration PASSO = Duration.ofMinutes(30);
    private static final Instant MADRUGADA = as("00:00");

    @Test
    void servicoPrecisaCaberInteiroAteOFimDoExpediente() {
        var turno = List.of(de("09:00", "11:00"));

        assertThat(livres(turno, 30, List.of(), MADRUGADA)).containsExactly("09:00", "09:30", "10:00", "10:30");
        assertThat(livres(turno, 60, List.of(), MADRUGADA)).containsExactly("09:00", "09:30", "10:00");
        assertThat(livres(turno, 45, List.of(), MADRUGADA)).containsExactly("09:00", "09:30", "10:00");
        assertThat(livres(turno, 121, List.of(), MADRUGADA)).isEmpty();
    }

    @Test
    void servicoNaoAtravessaOAlmoco() {
        var turnos = List.of(de("11:00", "12:00"), de("13:15", "14:15"));

        assertThat(livres(turnos, 60, List.of(), MADRUGADA)).containsExactly("11:00", "13:15");
        assertThat(livres(turnos, 30, List.of(), MADRUGADA)).containsExactly("11:00", "11:30", "13:15", "13:45");
    }

    @Test
    void ocupadoOuBloqueadoTiraTodoHorarioQueOAtravessa() {
        var turno = List.of(de("09:00", "12:00"));
        var bloqueio = List.of(de("10:15", "10:45"));

        assertThat(livres(turno, 30, bloqueio, MADRUGADA)).containsExactly("09:00", "09:30", "11:00", "11:30");
        // Uma hora começando às 9h30 invadiria o bloqueio.
        assertThat(livres(turno, 60, bloqueio, MADRUGADA)).containsExactly("09:00", "11:00");
    }

    @Test
    void intervalosEncostadosNaoSeSobrepoem() {
        var ocupados = List.of(de("09:00", "09:30"), de("10:00", "10:30"));

        assertThat(livres(List.of(de("09:00", "11:00")), 30, ocupados, MADRUGADA)).containsExactly("09:30", "10:30");
    }

    @Test
    void bloqueioQueComecouAntesETerminaDepoisFechaODia() {
        assertThat(livres(List.of(de("09:00", "12:00")), 30, List.of(de("00:00", "23:00")), MADRUGADA)).isEmpty();
    }

    @Test
    void horarioPassadoOuQueComecaAgoraNaoEOferecido() {
        assertThat(livres(List.of(de("09:00", "11:00")), 30, List.of(), as("09:30"))).containsExactly("10:00", "10:30");
    }

    @Test
    void periodosLivresSaoOsVaosEntreOsOcupadosEmQueCabeUmServico() {
        var turnos = List.of(de("09:00", "12:00"), de("13:00", "18:00"));
        var ocupados = List.of(de("15:00", "16:00"), de("08:00", "09:30"), de("09:30", "10:00"), de("13:20", "14:00"),
                de("15:30", "15:45")); // fora de ordem, encostados e sobrepostos

        assertThat(periodos(turnos, ocupados, MADRUGADA)).containsExactly("10:00-12:00", "14:00-15:00", "16:00-18:00");
        assertThat(periodos(turnos, ocupados, as("11:40"))).as("sobram só 20 minutos antes do almoço")
                .containsExactly("14:00-15:00", "16:00-18:00");
        assertThat(periodos(turnos, ocupados, as("17:30"))).containsExactly("17:30-18:00");
        assertThat(periodos(turnos, List.of(de("00:00", "23:00")), MADRUGADA)).isEmpty();
    }

    private static List<String> periodos(List<Intervalo> turnos, List<Intervalo> ocupados, Instant agora) {
        return CalculadoraDisponibilidade.periodosLivres(turnos, Duration.ofMinutes(30), ocupados, agora).stream()
                .map(i -> i.inicio().toString().substring(11, 16) + "-" + i.fim().toString().substring(11, 16)).toList();
    }

    private static List<String> livres(List<Intervalo> turnos, int minutos, List<Intervalo> ocupados, Instant agora) {
        return CalculadoraDisponibilidade.horariosLivres(turnos, Duration.ofMinutes(minutos), PASSO, ocupados, agora)
                .stream().map(i -> i.toString().substring(11, 16)).toList();
    }

    private static Intervalo de(String inicio, String fim) {
        return new Intervalo(as(inicio), as(fim));
    }

    private static Instant as(String hora) {
        return Instant.parse("2026-03-02T" + LocalTime.parse(hora) + ":00Z");
    }
}
