package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.core.barbearia.BarbeariaRepository;
import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.mensageria.conversa.Mensagem;
import com.henrique.barbearia.mensageria.conversa.MensagemRepository;
import com.henrique.barbearia.mensageria.envio.EnvioFalhouException;
import com.henrique.barbearia.mensageria.envio.EnvioMensagensService;
import com.henrique.barbearia.shared.ConfiguracaoGeral;
import java.util.function.LongConsumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/** Entrada da mensageria: descobre a barbearia, atende dentro de uma transação e envia depois do commit. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProcessadorMensagens {

    private final BarbeariaRepository barbearias;
    private final AtendimentoService atendimento;
    private final EnvioMensagensService envio;
    private final MensagemRepository mensagens;
    private final TransactionOperations transacao;

    @Async(ConfiguracaoGeral.EXECUTOR_MENSAGENS)
    public void processarEmSegundoPlano(MensagemRecebida mensagem) {
        processar(mensagem);
    }

    @Async(ConfiguracaoGeral.EXECUTOR_MENSAGENS)
    public void atualizarStatusEmSegundoPlano(String phoneNumberId, String whatsappMessageId, Mensagem.Status status) {
        naBarbeariaDo(phoneNumberId, id -> transacao.executeWithoutResult(
                t -> mensagens.avancarStatus(whatsappMessageId, id, status, status.anteriores())));
    }

    public void processar(MensagemRecebida mensagem) {
        naBarbeariaDo(mensagem.phoneNumberId(), barbeariaId -> {
            try {
                var resposta = atender(mensagem);
                resposta.mensagens().forEach(m -> envio.enviar(resposta.clienteId(), m));
            } catch (EnvioFalhouException e) {
                log.error("Barbearia {}: resposta não enviada. {}", barbeariaId, e.getMessage());
            } catch (RuntimeException e) {
                log.error("Barbearia {}: falha ao tratar a mensagem {}", barbeariaId, mensagem.whatsappMessageId(), e);
            }
        });
    }

    /** O painel pode mudar o mesmo horário neste instante. Nada foi gravado nem enviado, então é seguro repetir. */
    private AtendimentoService.Resposta atender(MensagemRecebida mensagem) {
        try {
            return atendimento.atender(mensagem);
        } catch (OptimisticLockingFailureException e) {
            return atendimento.atender(mensagem);
        }
    }

    private void naBarbeariaDo(String phoneNumberId, LongConsumer acao) {
        barbearias.findByWhatsappPhoneNumberIdAndAtivoTrue(phoneNumberId).ifPresentOrElse(
                b -> TenantContext.executarComo(b.getId(), () -> acao.accept(b.getId())),
                () -> log.warn("Webhook para phone_number_id sem barbearia ativa: {}", phoneNumberId));
    }
}
