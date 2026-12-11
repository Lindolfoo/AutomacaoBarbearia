package com.henrique.barbearia.core.cliente;

import com.henrique.barbearia.core.tenant.EntidadeDoTenant;
import jakarta.persistence.Entity;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;

@Entity
@DynamicUpdate // não regrava ultimo_convite_em, que o job altera por fora
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Cliente extends EntidadeDoTenant {

    private String nome;
    /** Formato da Meta, só dígitos com DDI (5511...). Nulo se o cliente usa nome de usuário no WhatsApp. */
    private String telefone;
    /** Identificador do cliente na Meta, único por empresa. Vem em toda mensagem, mesmo sem telefone. */
    private String whatsappUserId;
    private boolean anonimizado;
    /** Aceite para mensagens de reativação. Nulo = ainda não perguntamos. */
    private Boolean consentimentoMensagens;
    private Instant consentimentoEm;
    private Instant ultimaVisita;
    private Instant ultimoConviteEm;
    private Instant criadoEm;
    /** Anotações do dono. É dado pessoal: some na anonimização. */
    private String preferencias;

    public Cliente(String nome, String telefone, String whatsappUserId, Instant agora) {
        this.nome = nome;
        this.telefone = telefone;
        this.whatsappUserId = whatsappUserId;
        this.criadoEm = agora;
    }

    /** Falso para quem foi cadastrado no painel sem telefone. */
    public boolean temWhatsapp() {
        return telefone != null || whatsappUserId != null;
    }

    void anotarPreferencias(String preferencias) {
        this.preferencias = preferencias;
    }

    void completarContato(String telefone, String whatsappUserId) {
        this.telefone = telefone;
        this.whatsappUserId = whatsappUserId;
    }

    public void registrarConsentimento(boolean aceitou, Instant agora) {
        this.consentimentoMensagens = aceitou;
        this.consentimentoEm = agora;
    }

    public void registrarUltimaVisita(Instant quando) {
        this.ultimaVisita = quando;
    }

    void anonimizar() {
        this.nome = "Cliente removido";
        this.telefone = null;
        this.whatsappUserId = null;
        this.preferencias = null;
        this.anonimizado = true;
        this.consentimentoMensagens = false;
        this.consentimentoEm = null;
    }
}
