package com.henrique.barbearia.painel;

import com.henrique.barbearia.agenda.AgendamentoView;
import com.henrique.barbearia.agenda.ConsultaAgendaService.BloqueioView;
import com.henrique.barbearia.agenda.DisponibilidadeService.PeriodoLivre;
import com.henrique.barbearia.agenda.Profissional;
import com.henrique.barbearia.agenda.StatusAgendamento;
import com.henrique.barbearia.core.barbearia.Expediente;
import com.henrique.barbearia.shared.Formatos;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.IntStream;

/**
 * Agenda de um dia em colunas, uma por profissional. As posições são minutos contados da primeira hora mostrada;
 * o CSS converte minutos em altura.
 *
 * @param abre   primeira hora mostrada
 * @param fecha  última hora mostrada
 * @param agora  minuto da linha da hora atual; nulo se o dia não é hoje ou a hora está fora da grade
 */
record GradeDoDia(int abre, int fecha, List<Coluna> colunas, Integer agora) {

    private static final int MINUTOS_DO_DIA = 24 * 60;

    record Coluna(long profissionalId, String profissional, List<Bloco> blocos) {
    }

    /**
     * @param tipo classe de CSS: confirmado, agendado, concluido, faltou, atual, bloqueio, intervalo ou livre
     * @param link nulo = não abre nada
     */
    record Bloco(String tipo, int inicio, int duracao, String hora, String titulo, String detalhe, String link) {
    }

    /**
     * O que a grade mostra, já carregado do banco.
     *
     * @param expediente da barbearia neste dia; nulo = fechada
     * @param trabalham  horário de cada profissional neste dia; nulo = folga
     * @param podeMarcar em quais colunas o período livre abre o encaixe
     */
    record Conteudo(Expediente expediente, Map<Long, Expediente> trabalham, List<Profissional> profissionais,
                    List<AgendamentoView> agendamentos, List<BloqueioView> bloqueios, List<PeriodoLivre> livres,
                    Predicate<Long> podeMarcar) {
    }

    public List<Integer> horas() {
        return IntStream.rangeClosed(abre, fecha).boxed().toList();
    }

    public int minutos() {
        return (fecha - abre) * 60;
    }

    static GradeDoDia montar(LocalDate dia, ZoneId fuso, Instant agora, Conteudo c) {
        var regua = Regua.para(dia, fuso, c);
        var colunas = new LinkedHashMap<Long, Coluna>();
        c.profissionais().forEach(p -> colunas.put(p.getId(), new Coluna(p.getId(), p.getNome(), new ArrayList<>())));
        // Profissional desativado que ainda tem horário no dia continua aparecendo.
        c.agendamentos().forEach(a -> colunas.computeIfAbsent(a.profissionalId(),
                id -> new Coluna(id, a.profissional(), new ArrayList<>())));

        if (c.expediente() != null) {
            c.profissionais().forEach(p -> horasSemAtender(regua, c.trabalham().get(p.getId()))
                    .forEach(b -> adicionar(colunas, p.getId(), b)));
        }
        for (var b : c.bloqueios()) {
            adicionar(colunas, b.profissionalId(), regua.bloco("bloqueio", b.inicio(), b.fim(), "",
                    b.motivo() == null ? "Bloqueado" : b.motivo(), null, "/painel/bloqueios/" + b.id()));
        }
        for (var l : c.livres()) {
            String hora = Formatos.hora(l.inicio(), fuso);
            adicionar(colunas, l.profissionalId(), regua.bloco("livre", l.inicio(), l.fim(), hora, "Livre", null,
                     !c.podeMarcar().test(l.profissionalId()) ? null
                    : "/painel/encaixe?profissional=" + l.profissionalId() + "&dia=" + dia + "&hora=" + hora));
        }
        for (var a : c.agendamentos()) {
            boolean atual = a.pendente() && !a.inicio().isAfter(agora) && a.fim().isAfter(agora);
            adicionar(colunas, a.profissionalId(), regua.bloco(atual ? "atual" : a.status().name().toLowerCase(),
                    a.inicio(), a.fim(), Formatos.hora(a.inicio(), fuso), a.cliente(), detalhe(a, atual, agora),
                    "/painel/agendamentos/" + a.id()));
        }
        return new GradeDoDia(regua.abre(), regua.fecha(), List.copyOf(colunas.values()), regua.linhaDoAgora(agora));
    }

    /** @param e nulo = folga */
    private static List<Bloco> horasSemAtender(Regua regua, Expediente e) {
        int fim = (regua.fecha() - regua.abre()) * 60;
        if (e == null) {
            return List.of(semAtender(0, fim, "Folga"));
        }
        var blocos = new ArrayList<>(List.of(semAtender(0, regua.minuto(e.abre()), "Fora do horário"),
                semAtender(regua.minuto(e.fecha()), fim, "Fora do horário")));
        if (e.intervaloInicio() != null) {
            blocos.add(semAtender(regua.minuto(e.intervaloInicio()), regua.minuto(e.intervaloFim()), "Intervalo"));
        }
        return blocos;
    }

    private static Bloco semAtender(int de, int ate, String titulo) {
        return new Bloco("intervalo", de, ate - de, "", titulo, null, null);
    }

    private static String detalhe(AgendamentoView a, boolean atual, Instant agora) {
        if (atual) {
            return "Agora";
        }
        if (a.status() == StatusAgendamento.CONCLUIDO || a.status() == StatusAgendamento.FALTOU) {
            return a.status().rotulo();
        }
        return a.fim().isAfter(agora) ? a.servico() : "Sem baixa";
    }

    private static void adicionar(Map<Long, Coluna> colunas, long profissionalId, Bloco bloco) {
        var coluna = colunas.get(profissionalId);
        if (coluna != null && bloco.duracao() > 0) {
            coluna.blocos().add(bloco);
        }
    }

    /** Converte horários em posições e corta o que passa do período mostrado. */
    private record Regua(LocalDate dia, ZoneId fuso, int abre, int fecha) {

        /** Do abrir ao fechar, esticado para caber encaixe feito fora do expediente. */
        static Regua para(LocalDate dia, ZoneId fuso, Conteudo c) {
            var diaInteiro = new Regua(dia, fuso, 0, 24);
            var e = c.expediente();
            int inicio = e == null ? 9 * 60 : diaInteiro.minuto(e.abre());
            int fim = e == null ? 18 * 60 : diaInteiro.minuto(e.fecha());
            for (var a : c.agendamentos()) {
                inicio = Math.min(inicio, diaInteiro.minuto(a.inicio()));
                fim = Math.max(fim, diaInteiro.minuto(a.fim()));
            }
            return new Regua(dia, fuso, inicio / 60, Math.ceilDiv(fim, 60));
        }

        int minuto(LocalTime hora) {
            return hora.toSecondOfDay() / 60 - abre * 60;
        }

        int minuto(Instant instante) {
            long doDia = ChronoUnit.MINUTES.between(dia.atStartOfDay(), LocalDateTime.ofInstant(instante, fuso));
            return Math.clamp(Math.clamp(doDia, 0, MINUTOS_DO_DIA) - abre * 60L, 0, (fecha - abre) * 60);
        }

        Bloco bloco(String tipo, Instant de, Instant ate, String hora, String titulo, String detalhe, String link) {
            int inicio = minuto(de);
            return new Bloco(tipo, inicio, minuto(ate) - inicio, hora, titulo, detalhe, link);
        }

        Integer linhaDoAgora(Instant agora) {
            var local = LocalDateTime.ofInstant(agora, fuso);
            int posicao = minuto(local.toLocalTime());
            return local.toLocalDate().equals(dia) && posicao >= 0 && posicao <= (fecha - abre) * 60 ? posicao : null;
        }
    }
}
