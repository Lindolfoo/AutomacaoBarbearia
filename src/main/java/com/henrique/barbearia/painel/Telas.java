package com.henrique.barbearia.painel;

import com.henrique.barbearia.agenda.EventoAgenda;
import com.henrique.barbearia.agenda.StatusAgendamento;
import com.henrique.barbearia.core.barbearia.Barbearia;
import com.henrique.barbearia.core.seguranca.UsuarioLogado;
import com.henrique.barbearia.shared.Formatos;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;

/** Formatação usada nos templates: {@code ${@telas.hora(...)}}. */
@Component("telas")
class Telas {

    public String hora(Instant instante, Barbearia barbearia) {
        return Formatos.hora(instante, barbearia.fuso());
    }

    public String diaEHora(Instant instante, Barbearia barbearia) {
        return Formatos.diaEHora(instante, barbearia.fuso());
    }

    public String dia(LocalDate dia) {
        return Formatos.dia(dia);
    }

    /** Ex.: "quinta, 10 de dezembro". */
    public String diaPorExtenso(LocalDate dia) {
        return Formatos.diaPorExtenso(dia);
    }

    /** Ex.: "dezembro 2026". */
    public String mes(LocalDate dia) {
        return Formatos.mes(dia);
    }

    /** Ex.: "7 a 12 de dezembro" ou "30 de novembro a 5 de dezembro". */
    public String periodo(LocalDate de, LocalDate ate) {
        String fim = Formatos.diaDoMes(ate);
        return (de.getMonth() == ate.getMonth() ? de.getDayOfMonth() : Formatos.diaDoMes(de)) + " a " + fim;
    }

    /** Ex.: "qui". */
    public String diaDaSemana(LocalDate dia) {
        return Formatos.dia(dia).substring(0, 3);
    }

    /** Ex.: "mar/2026". */
    public String mesCurto(Instant instante, Barbearia barbearia) {
        return Formatos.mesCurto(instante, barbearia.fuso());
    }

    /** Ex.: "19 nov", com o ano se não for o atual. */
    public String diaCurto(Instant instante, LocalDate hoje, Barbearia barbearia) {
        return Formatos.diaCurto(instante.atZone(barbearia.fuso()).toLocalDate(), hoje);
    }

    /** Ex.: "Hoje, 14:00", "Amanhã, 9:30" ou "sex, 18/12 às 15:45". */
    public String quando(Instant instante, LocalDate hoje, Barbearia barbearia) {
        var dia = instante.atZone(barbearia.fuso()).toLocalDate();
        if (dia.equals(hoje)) {
            return "Hoje, " + hora(instante, barbearia);
        }
        return dia.equals(hoje.plusDays(1)) ? "Amanhã, " + hora(instante, barbearia) : diaEHora(instante, barbearia);
    }

    /** Ex.: "RS" para Rafael Souza. */
    public String iniciais(String nome) {
        var partes = nome.strip().split("\\s+");
        String letras = inicial(partes[0]) + (partes.length > 1 ? inicial(partes[partes.length - 1]) : "");
        return letras.toUpperCase();
    }

    private static String inicial(String palavra) {
        return palavra.isEmpty() ? "" : Character.toString(palavra.codePointAt(0));
    }

    public long diasDesde(Instant instante, LocalDate hoje, Barbearia barbearia) {
        return ChronoUnit.DAYS.between(instante.atZone(barbearia.fuso()).toLocalDate(), hoje);
    }

    public long minutos(Instant inicio, Instant fim) {
        return Duration.between(inicio, fim).toMinutes();
    }

    /** Texto do selo: para o dono, "agendado" significa que o cliente ainda não confirmou. */
    public String situacao(StatusAgendamento status) {
        return switch (status) {
            case AGENDADO -> "Aguardando";
            case CONFIRMADO -> "Confirmou";
            default -> status.rotulo();
        };
    }

    public String oQueFez(EventoAgenda.Tipo tipo) {
        return switch (tipo) {
            case MARCADO_PELO_CLIENTE -> "marcou";
            case REMARCADO -> "mudou para";
            case CANCELADO_PELO_CLIENTE -> "cancelou";
            case LEMBRETE_ENVIADO -> "recebeu o lembrete de";
        };
    }

    /** Sem os centavos quando são zero: "R$ 60". */
    public String reaisCurto(BigDecimal valor) {
        return Formatos.reais(valor).replaceFirst(",00$", "");
    }

    public String reais(BigDecimal valor) {
        return Formatos.reais(valor);
    }

    /** No encaixe, o barbeiro vê só o final: basta para reconhecer o cliente, sem dar acesso à lista de contatos. */
    public String telefone(String telefone, UsuarioLogado usuario) {
        return usuario.dono() || telefone == null ? telefone(telefone) : "final " + telefone.substring(telefone.length() - 4);
    }

    /** 5511919904130 vira (11) 91990-4130. */
    public String telefone(String telefone) {
        if (telefone == null) {
            return "sem telefone";
        }
        return telefone.replaceFirst("^55(\\d{2})(\\d{4,5})(\\d{4})$", "($1) $2-$3");
    }
}
