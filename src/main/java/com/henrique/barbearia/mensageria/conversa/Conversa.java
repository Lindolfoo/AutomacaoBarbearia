package com.henrique.barbearia.mensageria.conversa;

import com.henrique.barbearia.core.cliente.Cliente;
import com.henrique.barbearia.core.tenant.EntidadeDoTenant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.OneToOne;
import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@DynamicUpdate
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Conversa extends EntidadeDoTenant {

    /** Regra da Meta: texto livre só até 24 h depois da última mensagem do cliente. */
    private static final Duration JANELA = Duration.ofHours(24);
    /** Escolha abandonada há mais tempo que isso recomeça do menu. */
    private static final Duration VALIDADE_DA_ESCOLHA = Duration.ofHours(6);

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    private Cliente cliente;
    @Enumerated(EnumType.STRING)
    private EstadoConversa estadoAtual = EstadoConversa.INICIO;
    @Column(name = "contexto_json")
    @JdbcTypeCode(SqlTypes.JSON)
    private ContextoConversa contexto = ContextoConversa.VAZIO;
    private boolean pausadaParaHumano;
    private Instant ultimaMensagemClienteEm;
    private Instant atualizadaEm;

    public void registrarMensagemDoCliente(Instant agora) {
        boolean abandonada = ultimaMensagemClienteEm != null
                && ultimaMensagemClienteEm.plus(VALIDADE_DA_ESCOLHA).isBefore(agora);
        if (abandonada) {
            avancar(EstadoConversa.INICIO, ContextoConversa.VAZIO);
        }
        ultimaMensagemClienteEm = agora;
        atualizadaEm = agora;
    }

    public void avancar(EstadoConversa estado, ContextoConversa contexto) {
        this.estadoAtual = estado;
        this.contexto = contexto;
    }

    public void pausar() {
        pausadaParaHumano = true;
        avancar(EstadoConversa.INICIO, ContextoConversa.VAZIO);
    }

    public void retomar() {
        pausadaParaHumano = false;
    }

    public boolean dentroDaJanela(Instant agora) {
        return ultimaMensagemClienteEm != null && agora.isBefore(ultimaMensagemClienteEm.plus(JANELA));
    }
}
