package com.henrique.barbearia.mensageria.conversa;

import com.henrique.barbearia.core.tenant.EntidadeDoTenant;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Mensagem extends EntidadeDoTenant {

    public enum Direcao { ENTRADA, SAIDA }

    /** A ordem importa: a Meta pode entregar os avisos fora de ordem e o status nunca volta atrás. */
    public enum Status {
        RECEBIDA, ENVIADA, ENTREGUE, LIDA, FALHOU;

        public Set<Status> anteriores() {
            return EnumSet.range(RECEBIDA, values()[ordinal() - 1]);
        }
    }

    private Long conversaId;
    @Enumerated(EnumType.STRING)
    private Direcao direcao;
    private String conteudo;
    private String whatsappMessageId;
    private Instant enviadaEm;
    @Enumerated(EnumType.STRING)
    private Status status;

    /** @param whatsappMessageId nulo quando o envio falhou */
    public static Mensagem saida(long conversaId, String conteudo, String whatsappMessageId, Instant agora) {
        var m = new Mensagem();
        m.conversaId = conversaId;
        m.direcao = Direcao.SAIDA;
        m.conteudo = conteudo;
        m.whatsappMessageId = whatsappMessageId;
        m.enviadaEm = agora;
        m.status = whatsappMessageId == null ? Status.FALHOU : Status.ENVIADA;
        return m;
    }
}
