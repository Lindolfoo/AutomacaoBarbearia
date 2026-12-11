package com.henrique.barbearia.agenda;

import com.henrique.barbearia.core.cliente.Cliente;
import com.henrique.barbearia.core.tenant.EntidadeDoTenant;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;

@Entity
@DynamicUpdate // não regrava lembrete_enviado, que os jobs alteram por fora
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Agendamento extends EntidadeDoTenant {

    static final Duration ANTECEDENCIA_DO_LEMBRETE = Duration.ofHours(24);

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Cliente cliente;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Profissional profissional;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Servico servico;
    private Instant inicio;
    private Instant fim;
    /** Preço na hora da marcação: reajustar o serviço não muda o faturamento passado. */
    private BigDecimal preco;
    @Enumerated(EnumType.STRING)
    private StatusAgendamento status;
    private Instant lembrarEm;
    private boolean lembreteEnviado;
    /** Continua verdadeiro depois da baixa, quando o status já não diz se o cliente confirmou. */
    private boolean confirmado;
    private Instant criadoEm;
    /** Evita que a confirmação do cliente desfaça um cancelamento feito ao mesmo tempo no painel. */
    @Version
    private int versao;

    Agendamento(Cliente cliente, Profissional profissional, Servico servico, Instant inicio, Instant agora) {
        this.cliente = cliente;
        this.servico = servico;
        this.preco = servico.getPreco();
        this.criadoEm = agora;
        definirHorario(profissional, Intervalo.de(inicio, servico.duracao()), agora);
    }

    void remarcar(Profissional novoProfissional, Instant novoInicio, Instant agora) {
        exigirPendenteEFuturo(agora);
        definirHorario(novoProfissional, Intervalo.de(novoInicio, duracao()), agora);
    }

    /** O dono pode mudar também o atendimento que já devia ter começado. */
    void remarcarPelaBarbearia(Profissional novoProfissional, Instant novoInicio, Instant agora) {
        exigirPendente();
        definirHorario(novoProfissional, Intervalo.de(novoInicio, duracao()), agora);
    }

    void confirmar(Instant agora) {
        exigirPendenteEFuturo(agora);
        status = StatusAgendamento.CONFIRMADO;
        confirmado = true;
    }

    void cancelar(Instant agora) {
        exigirPendenteEFuturo(agora);
        status = StatusAgendamento.CANCELADO;
    }

    /** Aceita trocar falta por concluído e vice-versa, para corrigir um toque errado no painel. */
    void encerrar(StatusAgendamento resultado, Instant agora) {
        if (resultado != StatusAgendamento.CONCLUIDO && resultado != StatusAgendamento.FALTOU) {
            throw new IllegalArgumentException("Resultado inválido: " + resultado);
        }
        if (status == StatusAgendamento.CANCELADO) {
            throw new RegraDeNegocioException("Este horário foi cancelado.");
        }
        if (inicio.isAfter(agora)) {
            throw new RegraDeNegocioException("O atendimento ainda não começou.");
        }
        status = resultado;
    }

    public boolean pendente() {
        return StatusAgendamento.PENDENTES.contains(status);
    }

    public Duration duracao() {
        return Duration.between(inicio, fim);
    }

    private void definirHorario(Profissional profissional, Intervalo horario, Instant agora) {
        this.profissional = profissional;
        this.inicio = horario.inicio();
        this.fim = horario.fim();
        this.status = StatusAgendamento.AGENDADO;
        this.confirmado = false;
        // Quem marca com menos de 24 h acabou de combinar o horário e não precisa do lembrete.
        var lembrete = horario.inicio().minus(ANTECEDENCIA_DO_LEMBRETE);
        this.lembrarEm = lembrete.isAfter(agora) && cliente.temWhatsapp() ? lembrete : null;
        this.lembreteEnviado = false;
    }

    private void exigirPendente() {
        if (!pendente()) {
            throw new RegraDeNegocioException("Este horário não está mais ativo (" + status.rotulo().toLowerCase() + ").");
        }
    }

    private void exigirPendenteEFuturo(Instant agora) {
        exigirPendente();
        if (!inicio.isAfter(agora)) {
            throw new RegraDeNegocioException("Este horário já começou.");
        }
    }
}
