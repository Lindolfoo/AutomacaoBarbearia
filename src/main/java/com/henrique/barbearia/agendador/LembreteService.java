package com.henrique.barbearia.agendador;

import com.henrique.barbearia.agenda.AgendaService;
import com.henrique.barbearia.agenda.AgendamentoRepository;
import com.henrique.barbearia.agenda.ConsultaAgendaService;
import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.mensageria.envio.EnvioFalhouException;
import com.henrique.barbearia.mensageria.envio.EnvioMensagensService;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Template;
import com.henrique.barbearia.mensageria.fluxo.Acoes;
import com.henrique.barbearia.shared.Formatos;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

@Slf4j
@Service
@RequiredArgsConstructor
public class LembreteService {

    static final String TEMPLATE = "lembrete_agendamento";

    private final AgendamentoRepository agendamentos;
    private final AgendaService agenda;
    private final ConsultaAgendaService consulta;
    private final BarbeariaService barbearias;
    private final EnvioMensagensService envio;
    private final TransactionOperations transacao;
    private final Clock clock;

    /** Envia os lembretes pendentes da barbearia atual. */
    public void enviarPendentes() {
        for (long id : agendamentos.comLembretePendente(clock.instant())) {
            try {
                enviarUmaVez(id);
            } catch (RuntimeException e) {
                log.error("Barbearia {}: falha no lembrete do agendamento {}", TenantContext.atual(), id, e);
            }
        }
    }

    /**
     * Reserva, envia e, se a falha for passageira, devolve para a próxima rodada. Se o servidor cair entre a
     * reserva e o envio, o cliente fica sem lembrete, o que é melhor do que receber dois.
     */
    private void enviarUmaVez(long id) {
        long barbeariaId = TenantContext.atual();
        boolean reservado = transacao.execute(
                t -> agendamentos.reservarLembrete(id, barbeariaId, clock.instant()) == 1);
        if (!reservado) {
            return;
        }
        try {
            enviar(id);
            agenda.registrarLembreteEnviado(id);
        } catch (EnvioFalhouException e) {
            log.error("Barbearia {}: lembrete do agendamento {} não enviado. {}", barbeariaId, id, e.getMessage());
            if (e.isTemporaria()) {
                transacao.executeWithoutResult(t -> agendamentos.devolverLembrete(id, barbeariaId));
            }
        }
    }

    private void enviar(long id) {
        var h = consulta.buscar(id).orElseThrow();
        var barbearia = barbearias.atual();
        String quando = Formatos.diaEHora(h.inicio(), barbearia.fuso());
        envio.enviar(h.clienteId(), new Template(TEMPLATE,
                List.of(h.cliente(), barbearia.getNome(), quando, h.servico(), h.profissional()),
                List.of(Acoes.com(Acoes.CONFIRMAR, id, "Confirmo"),
                        Acoes.com(Acoes.CANCELAR, id, "Cancelar"),
                        Acoes.com(Acoes.REMARCAR, id, "Remarcar")),
                "Olá, " + h.cliente() + "! Lembrete do seu horário na " + barbearia.getNome() + ": " + quando + ", "
                        + h.servico() + " com " + h.profissional() + ". Podemos contar com você?"));
    }
}
