package com.henrique.barbearia.core.barbearia;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Duration;
import java.time.ZoneId;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Barbearia {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String nome;
    private String telefoneWhatsapp;
    /** Identificador do número na Meta: é ele que diz de qual barbearia é cada mensagem recebida. */
    private String whatsappPhoneNumberId;
    /** Quem é avisado quando um cliente pede atendente. Nulo = só o contador do painel. */
    private String telefoneAvisos;
    /** Avisar também quando um cliente marca, remarca ou cancela pelo robô. */
    private boolean avisarAgenda;
    private String endereco;
    private String logo;
    private String fusoHorario = "America/Sao_Paulo";
    private int passoAgendaMin = 30;
    private int diasReativacao = 30;
    private int horasPausaHumano = 12;
    private String plano = "BASICO";
    private boolean ativo = true;

    public Barbearia(String nome, String telefoneWhatsapp, String whatsappPhoneNumberId, String endereco, String logo) {
        this.nome = nome;
        this.telefoneWhatsapp = telefoneWhatsapp;
        this.whatsappPhoneNumberId = whatsappPhoneNumberId;
        this.endereco = endereco;
        this.logo = logo;
    }

    public void configurar(String nome, String endereco, String telefoneAvisos, boolean avisarAgenda, int passoAgendaMin,
                           int diasReativacao, int horasPausaHumano) {
        this.nome = nome;
        this.endereco = endereco;
        this.telefoneAvisos = telefoneAvisos;
        this.avisarAgenda = avisarAgenda;
        this.passoAgendaMin = passoAgendaMin;
        this.diasReativacao = diasReativacao;
        this.horasPausaHumano = horasPausaHumano;
    }

    public ZoneId fuso() {
        return ZoneId.of(fusoHorario);
    }

    public Duration passoAgenda() {
        return Duration.ofMinutes(passoAgendaMin);
    }
}
