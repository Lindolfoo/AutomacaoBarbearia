package com.henrique.barbearia.painel;

import com.henrique.barbearia.core.barbearia.BarbeariaService.DiaDeFuncionamento;
import com.henrique.barbearia.core.barbearia.Expediente;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Formulário dos sete dias da semana, usado para a barbearia e para cada profissional. Cada dia chega em campos
 * com o nome dele como prefixo: {@code MONDAY.abre}, {@code MONDAY.fecha}...
 */
final class ExpedienteForm {

    record Linha(DayOfWeek dia, String nome, boolean aberto, LocalTime abre, LocalTime fecha,
                 LocalTime intervaloInicio, LocalTime intervaloFim) {
    }

    private static final List<String> NOMES = List.of("Segunda", "Terça", "Quarta", "Quinta", "Sexta", "Sábado", "Domingo");

    private ExpedienteForm() {
    }

    static List<Linha> linhas(Map<DayOfWeek, Expediente> atuais) {
        return Arrays.stream(DayOfWeek.values()).map(dia -> {
            var e = atuais.get(dia);
            String nome = NOMES.get(dia.ordinal());
            return e == null
                    ? new Linha(dia, nome, false, LocalTime.of(9, 0), LocalTime.of(19, 0), null, null)
                    : new Linha(dia, nome, true, e.abre(), e.fecha(), e.intervaloInicio(), e.intervaloFim());
        }).toList();
    }

    static List<DiaDeFuncionamento> ler(Map<String, String> campos) {
        return Arrays.stream(DayOfWeek.values()).map(dia -> new DiaDeFuncionamento(
                dia, campos.containsKey(dia + ".aberto"),
                hora(campos, dia + ".abre"), hora(campos, dia + ".fecha"),
                hora(campos, dia + ".intervaloInicio"), hora(campos, dia + ".intervaloFim"))).toList();
    }

    private static LocalTime hora(Map<String, String> campos, String nome) {
        String valor = campos.get(nome);
        try {
            return valor == null || valor.isBlank() ? null : LocalTime.parse(valor);
        } catch (DateTimeParseException e) {
            throw new RegraDeNegocioException("Horário inválido: " + valor);
        }
    }
}
