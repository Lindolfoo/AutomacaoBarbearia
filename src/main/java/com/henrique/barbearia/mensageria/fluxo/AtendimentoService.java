package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.cliente.ClienteService;
import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.mensageria.conversa.ConversaRepository;
import com.henrique.barbearia.mensageria.conversa.MensagemRepository;
import com.henrique.barbearia.mensageria.envio.MensagemSaida;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Parte transacional do atendimento: registra a mensagem e decide a resposta, sem enviar nada. */
@Service
@RequiredArgsConstructor
class AtendimentoService {

    record Resposta(long clienteId, List<MensagemSaida> mensagens) {
    }

    private final BarbeariaService barbearias;
    private final ClienteService clientes;
    private final ConversaRepository conversas;
    private final MensagemRepository mensagens;
    private final MaquinaDeEstados maquina;
    private final Clock clock;

    @Transactional
    Resposta atender(MensagemRecebida mensagem) {
        var agora = clock.instant();
        long barbeariaId = TenantContext.atual();
        var cliente = clientes.obterOuCriar(mensagem.telefone(), mensagem.whatsappUserId(), mensagem.nomePerfil());
        conversas.inserirSeNova(barbeariaId, cliente.getId(), agora);
        var conversa = conversas.travarDoCliente(cliente.getId()).orElseThrow();

        boolean nova = mensagens.registrarRecebida(barbeariaId, conversa.getId(), mensagem.texto(),
                mensagem.whatsappMessageId(), agora) == 1;
        if (!nova) {
            return new Resposta(cliente.getId(), List.of());
        }
        conversa.registrarMensagemDoCliente(agora);
        return new Resposta(cliente.getId(),
                maquina.avancar(new Atendimento(barbearias.atual(), cliente), conversa, mensagem));
    }
}
