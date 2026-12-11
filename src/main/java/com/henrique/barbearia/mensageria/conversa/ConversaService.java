package com.henrique.barbearia.mensageria.conversa;

import com.henrique.barbearia.core.cliente.ClienteAnonimizado;
import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.shared.NaoEncontradoException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Conversas vistas pelo painel. */
@Service
@RequiredArgsConstructor
@Transactional
public class ConversaService {

    public record ConversaView(long id, long clienteId, String cliente, String telefone, boolean pausada,
                               boolean janelaAberta, Instant atualizadaEm) {
    }

    public record MensagemView(boolean doCliente, String conteudo, Instant enviadaEm, boolean falhou) {
    }

    private static final int MAXIMO_DE_CONVERSAS = 50;
    private static final int MAXIMO_DE_MENSAGENS = 100;

    private final ConversaRepository conversas;
    private final MensagemRepository mensagens;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<ConversaView> recentes() {
        return conversas.recentes(Limit.of(MAXIMO_DE_CONVERSAS)).stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public ConversaView buscar(long id) {
        return view(obter(id));
    }

    @Transactional(readOnly = true)
    public Optional<Long> idDoCliente(long clienteId) {
        return conversas.doCliente(clienteId).map(Conversa::getId);
    }

    /** Da mais nova para a mais antiga. */
    @Transactional(readOnly = true)
    public List<MensagemView> mensagens(long conversaId) {
        return mensagens.findByConversaIdOrderByIdDesc(conversaId, Limit.of(MAXIMO_DE_MENSAGENS)).stream()
                .map(m -> new MensagemView(m.getDirecao() == Mensagem.Direcao.ENTRADA, m.getConteudo(),
                        m.getEnviadaEm(), m.getStatus() == Mensagem.Status.FALHOU))
                .toList();
    }

    @Transactional(readOnly = true)
    public long aguardandoAtendente() {
        return conversas.countByPausadaParaHumanoTrue();
    }

    public void pausar(long id) {
        obter(id).pausar();
        conversas.registrarAtividade(id, TenantContext.atual(), clock.instant());
    }

    public void retomar(long id) {
        obter(id).retomar();
    }

    /** Devolve ao robô as conversas pausadas sem nenhuma mensagem desde {@code paradaAntesDe}. */
    public int retomarParadas(Instant paradaAntesDe) {
        return conversas.retomarParadas(TenantContext.atual(), paradaAntesDe);
    }

    @EventListener
    void aoAnonimizar(ClienteAnonimizado evento) {
        conversas.doCliente(evento.clienteId()).ifPresent(c -> {
            mensagens.apagarDaConversa(c.getId(), TenantContext.atual());
            conversas.delete(c);
        });
    }

    private Conversa obter(long id) {
        return conversas.buscarComCliente(id).orElseThrow(() -> new NaoEncontradoException("Conversa não encontrada."));
    }

    private ConversaView view(Conversa c) {
        return new ConversaView(c.getId(), c.getCliente().getId(), c.getCliente().getNome(),
                c.getCliente().getTelefone(), c.isPausadaParaHumano(), c.dentroDaJanela(clock.instant()),
                c.getAtualizadaEm());
    }
}
