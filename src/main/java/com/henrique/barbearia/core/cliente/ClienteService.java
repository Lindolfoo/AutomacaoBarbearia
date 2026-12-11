package com.henrique.barbearia.core.cliente;

import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.shared.NaoEncontradoException;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import com.henrique.barbearia.shared.Telefones;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ClienteService {

    private static final int MAXIMO_NA_BUSCA = 50;
    private static final int MAXIMO_DE_PREFERENCIAS = 500;

    private final ClienteRepository clientes;
    private final ApplicationEventPublisher eventos;
    private final Clock clock;

    /**
     * Encontra o cliente pelo id da Meta ou pelo telefone. Pelo menos um dos dois é obrigatório, e o que
     * faltar no cadastro é completado quando aparecer.
     */
    @Transactional
    public Cliente obterOuCriar(String telefone, String whatsappUserId, String nomePerfil) {
        if (telefone == null && whatsappUserId == null) {
            throw new IllegalArgumentException("Mensagem sem telefone e sem id do cliente");
        }
        return localizar(telefone, whatsappUserId).orElseGet(() -> {
            String nome = nomePerfil == null || nomePerfil.isBlank() ? "Cliente" : nomePerfil.strip();
            clientes.inserirSeNovo(TenantContext.atual(), limitar(nome), telefone, whatsappUserId,
                    clock.instant());
            return localizar(telefone, whatsappUserId).orElseThrow();
        });
    }

    private Optional<Cliente> localizar(String telefone, String whatsappUserId) {
        var porId = whatsappUserId == null ? Optional.<Cliente>empty() : clientes.findByWhatsappUserId(whatsappUserId);
        var porTelefone = telefone == null ? Optional.<Cliente>empty() : clientes.findByTelefone(telefone)
                .or(() -> Telefones.comOuSemNonoDigito(telefone).flatMap(clientes::findByTelefone));
        if (porId.isPresent()) {
            if (telefone != null && porTelefone.isEmpty()) {
                porId.get().completarContato(telefone, whatsappUserId);
            }
            return porId;
        }
        if (whatsappUserId != null) {
            porTelefone.ifPresent(c -> c.completarContato(telefone, whatsappUserId));
        }
        return porTelefone;
    }

    /** Cadastro feito no painel. Com um telefone já conhecido, devolve o cliente que existe. */
    @Transactional
    public Cliente cadastrar(String nome, String telefone) {
        if (nome == null || nome.isBlank()) {
            throw new RegraDeNegocioException("Informe o nome do cliente.");
        }
        String numero = Telefones.normalizar(telefone);
        return numero == null
                ? clientes.save(new Cliente(limitar(nome.strip()), null, null, clock.instant()))
                : obterOuCriar(numero, null, nome);
    }

    @Transactional(readOnly = true)
    public Cliente buscarPorId(long id) {
        return clientes.findById(id).filter(c -> !c.isAnonimizado())
                .orElseThrow(() -> new NaoEncontradoException("Cliente não encontrado."));
    }

    @Transactional
    public void anotarPreferencias(long clienteId, String texto) {
        String preferencias = texto == null || texto.isBlank() ? null : texto.strip();
        if (preferencias != null && preferencias.length() > MAXIMO_DE_PREFERENCIAS) {
            throw new RegraDeNegocioException("As preferências podem ter até " + MAXIMO_DE_PREFERENCIAS + " caracteres.");
        }
        var cliente = obter(clienteId);
        if (cliente.isAnonimizado()) {
            throw new NaoEncontradoException("Cliente não encontrado.");
        }
        cliente.anotarPreferencias(preferencias);
    }

    @Transactional(readOnly = true)
    public List<Cliente> buscar(String busca) {
        return clientes.buscar(busca == null ? "" : busca.strip(), Limit.of(MAXIMO_NA_BUSCA));
    }

    @Transactional
    public void registrarConsentimento(long clienteId, boolean aceitou) {
        obter(clienteId).registrarConsentimento(aceitou, clock.instant());
    }

    /** Pedido de exclusão (LGPD): apaga os dados pessoais e mantém o histórico sem identificação. */
    @Transactional
    public void anonimizar(long clienteId) {
        var cliente = obter(clienteId);
        eventos.publishEvent(new ClienteAnonimizado(clienteId));
        cliente.anonimizar();
    }

    /** Trava sempre o cliente primeiro, na mesma ordem do atendimento, para não haver deadlock. */
    private Cliente obter(long id) {
        return clientes.travar(id).orElseThrow(() -> new NaoEncontradoException("Cliente não encontrado."));
    }

    private static String limitar(String nome) {
        return nome.length() <= 120 ? nome : nome.substring(0, 120);
    }
}
