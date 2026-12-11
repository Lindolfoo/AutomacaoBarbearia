package com.henrique.barbearia.core.barbearia;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.henrique.barbearia.shared.RegraDeNegocioException;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ExpedienteTest {

    /** Barbearia das 9 às 18. O último campo é o horário que sobra ("-" = não atende). */
    @ParameterizedTest
    @CsvSource(nullValues = "", value = {
            "10:00, 16:00, 12:00, 13:00, 10:00 12:00 13:00 16:00", // cabe inteiro
            "08:00, 20:00, 12:00, 13:00, 09:00 12:00 13:00 18:00", // cortado nas duas pontas
            "08:00, 20:00, , , 09:00 18:00",
            "07:00, 14:00, 08:00, 08:30, 09:00 14:00", // intervalo antes de abrir
            "07:00, 14:00, 08:30, 10:00, 10:00 14:00", // abre no meio do intervalo
            "14:00, 22:00, 17:30, 18:30, 14:00 17:30", // fecha no meio do intervalo
            "14:00, 22:00, 19:00, 20:00, 14:00 18:00",
            "08:00, 20:00, 08:30, 19:00, -",
            "19:00, 22:00, , , -",
            "06:00, 09:00, , , -"})
    void horarioDoProfissionalFicaDentroDasPortasAbertas(LocalTime abre, LocalTime fecha, LocalTime de, LocalTime ate,
                                                         String esperado) {
        var barbearia = new Expediente(LocalTime.of(9, 0), LocalTime.of(18, 0), LocalTime.NOON, LocalTime.of(13, 0));
        String sobra = new Expediente(abre, fecha, de, ate).dentroDe(barbearia)
                .map(e -> e.intervaloInicio() == null ? e.abre() + " " + e.fecha()
                        : e.abre() + " " + e.intervaloInicio() + " " + e.intervaloFim() + " " + e.fecha())
                .orElse("-");
        assertThat(sobra).isEqualTo(esperado);
    }

    @Test
    void recusaHorariosQueNaoFazemSentido() {
        recusa("18:00", "09:00", null, null, "antes do de fechar");
        recusa("09:00", null, null, null, "antes do de fechar");
        recusa("09:00", "18:00", "12:00", null, "início e o fim");
        recusa("09:00", "18:00", "13:00", "12:00", "dentro do expediente");
        recusa("09:00", "18:00", "08:00", "10:00", "dentro do expediente");
    }

    private static void recusa(String abre, String fecha, String de, String ate, String mensagem) {
        assertThatThrownBy(() -> new Expediente(hora(abre), hora(fecha), hora(de), hora(ate)))
                .isInstanceOf(RegraDeNegocioException.class).hasMessageContaining(mensagem);
    }

    private static LocalTime hora(String texto) {
        return texto == null ? null : LocalTime.parse(texto);
    }
}
