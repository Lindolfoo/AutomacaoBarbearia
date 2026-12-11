package com.henrique.barbearia.mensageria.envio;

import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.mensageria.conversa.ConversaRepository;
import com.henrique.barbearia.mensageria.conversa.Mensagem;
import com.henrique.barbearia.mensageria.conversa.MensagemRepository;
import com.henrique.barbearia.mensageria.envio.ProvedorMensagens.Destino;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Envia e registra no histórico. Deve ser chamado fora de transação: a Meta pode demorar segundos, e nesse
 * tempo uma transação aberta seguraria travas e conexão do banco.
 */
@Service
@RequiredArgsConstructor
public class EnvioMensagensService {

    private record Preparo(Destino destino, long conversaId, boolean janelaAberta) {
    }

    private final ProvedorMensagens provedor;
    private final BarbeariaService barbearias;
    private final ConversaRepository conversas;
    private final MensagemRepository mensagens;
    private final TransactionOperations transacao;
    private final Clock clock;

    /** Fora da janela de 24 h só {@link MensagemSaida.Template} é aceito. */
    public boolean janelaAberta(long clienteId) {
        return transacao.execute(t -> conversas.doCliente(clienteId)
                .map(c -> c.dentroDaJanela(clock.instant())).orElse(false));
    }

    /** @throws EnvioFalhouException a tentativa também fica registrada no histórico como falha */
    public void enviar(long clienteId, MensagemSaida mensagem) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Envio de mensagem dentro de transação");
        }
        var preparo = preparar(clienteId, mensagem);
        if (!preparo.janelaAberta() && !(mensagem instanceof MensagemSaida.Template)) {
            throw new EnvioFalhouException("Janela de 24 h fechada para texto livre", false, null);
        }
        try {
            registrar(preparo.conversaId(), mensagem, provedor.enviar(preparo.destino(), mensagem));
        } catch (EnvioFalhouException e) {
            registrar(preparo.conversaId(), mensagem, null);
            throw e;
        }
    }

    private Preparo preparar(long clienteId, MensagemSaida mensagem) {
        return transacao.execute(t -> {
            if (mensagem instanceof MensagemSaida.Template) {
                // Cliente cadastrado pelo dono ainda não escreveu: o modelo abre a conversa.
                conversas.inserirSeNova(TenantContext.atual(), clienteId, clock.instant());
            }
            var conversa = conversas.doCliente(clienteId).orElseThrow(
                    () -> new EnvioFalhouException("Cliente sem conversa no WhatsApp", false, null));
            var cliente = conversa.getCliente();
            if (!cliente.temWhatsapp()) {
                throw new EnvioFalhouException("Cliente sem WhatsApp cadastrado", false, null);
            }
            return new Preparo(
                    new Destino(barbearias.atual().getWhatsappPhoneNumberId(), cliente.getTelefone(), cliente.getWhatsappUserId()),
                    conversa.getId(), conversa.dentroDaJanela(clock.instant()));
        });
    }

    private void registrar(long conversaId, MensagemSaida mensagem, String whatsappId) {
        transacao.executeWithoutResult(t -> {
            var agora = clock.instant();
            mensagens.save(Mensagem.saida(conversaId, mensagem.resumo(), whatsappId, agora));
            conversas.registrarAtividade(conversaId, TenantContext.atual(), agora);
        });
    }
}
