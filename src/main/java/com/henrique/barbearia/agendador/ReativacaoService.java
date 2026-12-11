package com.henrique.barbearia.agendador;

import com.henrique.barbearia.agenda.AgendamentoRepository;
import com.henrique.barbearia.core.barbearia.Barbearia;
import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.cliente.ClienteRepository;
import com.henrique.barbearia.mensageria.envio.EnvioFalhouException;
import com.henrique.barbearia.mensageria.envio.EnvioMensagensService;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Template;
import com.henrique.barbearia.mensageria.fluxo.Acoes;
import com.henrique.barbearia.shared.NaoEncontradoException;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/** Convida a voltar quem aceitou receber mensagens e não aparece há algum tempo. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReativacaoService {

    static final String TEMPLATE = "convite_retorno";
    private static final Duration ENTRE_CONVITES = Duration.ofDays(30);
    private static final int MAXIMO_NA_LISTA = 30;

    /** @param convidadoHa dias desde o último convite, se ele ainda impede um novo; senão, nulo */
    public record SumidoView(long id, String nome, long dias, boolean autorizou, Long convidadoHa) {

        public boolean podeConvidar() {
            return autorizou && convidadoHa == null;
        }
    }

    private final AgendamentoRepository agendamentos;
    private final ClienteRepository clientes;
    private final BarbeariaService barbearias;
    private final EnvioMensagensService envio;
    private final TransactionOperations transacao;
    private final Clock clock;

    /** Convida os clientes sumidos da barbearia atual. */
    public void convidarSumidos() {
        var barbearia = barbearias.atual();
        var agora = clock.instant();
        var limiteConvite = agora.minus(ENTRE_CONVITES);
        var sumidos = agendamentos.clientesParaReativar(
                agora.minus(Duration.ofDays(barbearia.getDiasReativacao())), limiteConvite);
        for (long id : sumidos) {
            // Sem devolução em caso de falha: convite é marketing, melhor faltar um do que insistir.
            boolean reservado = transacao.execute(
                    t -> clientes.reservarConvite(id, barbearia.getId(), agora, limiteConvite) == 1);
            if (reservado) {
                convidar(barbearia, id);
            }
        }
    }

    public List<SumidoView> sumidos() {
        var agora = clock.instant();
        return agendamentos.sumidos(agora.minus(Duration.ofDays(barbearias.atual().getDiasReativacao())),
                        Limit.of(MAXIMO_NA_LISTA)).stream()
                .map(s -> new SumidoView(s.id(), s.nome(), Duration.between(s.ultimaVisita(), agora).toDays(),
                        Boolean.TRUE.equals(s.consentimento()),
                        s.ultimoConviteEm() != null && s.ultimoConviteEm().isAfter(agora.minus(ENTRE_CONVITES))
                                ? Duration.between(s.ultimoConviteEm(), agora).toDays() : null))
                .toList();
    }

    /** Convite pedido pelo dono. Vale a mesma regra do automático: só com autorização e no máximo um por mês. */
    public void convidarAgora(long clienteId) {
        var barbearia = barbearias.atual();
        var agora = clock.instant();
        var cliente = clientes.findById(clienteId)
                .orElseThrow(() -> new NaoEncontradoException("Cliente não encontrado."));
        boolean reservado = transacao.execute(t -> clientes.reservarConvite(
                clienteId, barbearia.getId(), agora, agora.minus(ENTRE_CONVITES)) == 1);
        if (!reservado) {
            throw new RegraDeNegocioException("Este cliente não autorizou convites ou já foi convidado há menos de 30 dias.");
        }
        try {
            enviarConvite(barbearia, clienteId, cliente.getNome());
        } catch (EnvioFalhouException e) {
            transacao.executeWithoutResult(
                    t -> clientes.devolverConvite(clienteId, barbearia.getId(), cliente.getUltimoConviteEm()));
            throw e;
        }
    }

    private void enviarConvite(Barbearia barbearia, long clienteId, String nome) {
        envio.enviar(clienteId, new Template(TEMPLATE, List.of(nome, barbearia.getNome()),
                List.of(Acoes.AGENDAR, Acoes.PARAR_CONVITES),
                "Olá, " + nome + "! Faz um tempo que você não aparece na " + barbearia.getNome()
                        + ". Que tal marcar um horário? Para não receber mais convites, toque em PARAR."));
    }

    private void convidar(Barbearia barbearia, long clienteId) {
        try {
            String nome = clientes.findById(clienteId).orElseThrow().getNome();
            enviarConvite(barbearia, clienteId, nome);
        } catch (EnvioFalhouException e) {
            log.error("Barbearia {}: convite ao cliente {} não enviado. {}", barbearia.getId(), clienteId, e.getMessage());
        } catch (RuntimeException e) {
            log.error("Barbearia {}: falha no convite ao cliente {}", barbearia.getId(), clienteId, e);
        }
    }
}
