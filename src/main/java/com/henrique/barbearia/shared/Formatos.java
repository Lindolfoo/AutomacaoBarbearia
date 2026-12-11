package com.henrique.barbearia.shared;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Datas e valores no formato brasileiro, usados no WhatsApp e no painel. */
public final class Formatos {

    private static final Locale BRASIL = Locale.of("pt", "BR");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm", BRASIL);
    private static final DateTimeFormatter DIA_DA_SEMANA = DateTimeFormatter.ofPattern("EEEE, dd/MM", BRASIL);
    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("EEE, dd/MM", BRASIL);

    private static final DateTimeFormatter DIA_POR_EXTENSO = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", BRASIL);
    private static final DateTimeFormatter DIA_DO_MES = DateTimeFormatter.ofPattern("d 'de' MMMM", BRASIL);
    private static final DateTimeFormatter MES = DateTimeFormatter.ofPattern("MMMM yyyy", BRASIL);
    private static final DateTimeFormatter MES_CURTO = DateTimeFormatter.ofPattern("MMM/yyyy", BRASIL);
    private static final DateTimeFormatter DIA_CURTO = DateTimeFormatter.ofPattern("d MMM", BRASIL);
    private static final DateTimeFormatter DIA_CURTO_COM_ANO = DateTimeFormatter.ofPattern("d MMM yyyy", BRASIL);

    private Formatos() {
    }

    public static String hora(Instant instante, ZoneId fuso) {
        return HORA.format(instante.atZone(fuso));
    }

    /** Ex.: "qui, 12/11". */
    public static String dia(LocalDate dia) {
        return DIA.format(dia).replace(".", "");
    }

    /** Ex.: "qui, 12/11 às 14:30". */
    public static String diaEHora(Instant instante, ZoneId fuso) {
        return dia(instante.atZone(fuso).toLocalDate()) + " às " + hora(instante, fuso);
    }

    /** Ex.: "sexta, 11/12, às 15:45". Para frases; em listas, use {@link #diaEHora}. */
    public static String quando(Instant instante, ZoneId fuso) {
        return DIA_DA_SEMANA.format(instante.atZone(fuso)).replace("-feira", "") + ", às " + hora(instante, fuso);
    }

    /** Ex.: "hoje às 15:45", "amanhã às 15:45" ou, mais longe, "sexta, 11/12, às 15:45". */
    public static String quandoRelativo(Instant instante, Instant agora, ZoneId fuso) {
        var dia = instante.atZone(fuso).toLocalDate();
        var hoje = agora.atZone(fuso).toLocalDate();
        if (dia.equals(hoje)) {
            return "hoje às " + hora(instante, fuso);
        }
        return dia.equals(hoje.plusDays(1)) ? "amanhã às " + hora(instante, fuso) : quando(instante, fuso);
    }

    /** Ex.: "quinta, 10 de dezembro". */
    public static String diaPorExtenso(LocalDate dia) {
        return DIA_POR_EXTENSO.format(dia).replace("-feira", "");
    }

    /** Ex.: "10 de dezembro". */
    public static String diaDoMes(LocalDate dia) {
        return DIA_DO_MES.format(dia);
    }

    /** Ex.: "dezembro 2026". */
    public static String mes(LocalDate dia) {
        return MES.format(dia);
    }

    /** Ex.: "mar/2026". */
    public static String mesCurto(Instant instante, ZoneId fuso) {
        return MES_CURTO.format(instante.atZone(fuso)).replace(".", "");
    }

    /** Ex.: "19 nov"; em outro ano, "19 nov 2025". */
    public static String diaCurto(LocalDate dia, LocalDate hoje) {
        return (dia.getYear() == hoje.getYear() ? DIA_CURTO : DIA_CURTO_COM_ANO).format(dia).replace(".", "");
    }

    /** Ex.: "R$ 1.035,50". */
    public static String reais(BigDecimal valor) {
        return NumberFormat.getCurrencyInstance(BRASIL).format(valor).replace(' ', ' ');
    }
}
