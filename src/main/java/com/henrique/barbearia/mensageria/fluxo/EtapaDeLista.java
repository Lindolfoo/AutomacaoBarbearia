package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.mensageria.conversa.ContextoConversa;
import com.henrique.barbearia.mensageria.conversa.EstadoConversa;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Lista;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Opcao;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Texto;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Etapa em que o cliente escolhe um item de uma lista, com páginas quando há mais de 10. */
abstract class EtapaDeLista implements EtapaHandler {

    private final EstadoConversa estado;
    private final String prefixo;

    EtapaDeLista(EstadoConversa estado, String prefixo) {
        this.estado = estado;
        this.prefixo = prefixo;
    }

    abstract Lista lista(ContextoConversa contexto, List<Opcao> pagina);

    abstract List<Opcao> opcoes(Atendimento atendimento, ContextoConversa contexto);

    /** Linhas repetidas no fim de todas as páginas. */
    List<Opcao> fixas() {
        return List.of();
    }

    abstract Passo semOpcoes(Atendimento atendimento, ContextoConversa contexto);

    /** @param valor parte do id depois do prefixo; pode ser de uma lista antiga, então precisa ser conferido */
    abstract Passo escolher(Atendimento atendimento, ContextoConversa contexto, String valor);

    @Override
    public final Set<EstadoConversa> estados() {
        return Set.of(estado);
    }

    /**
     * Só o serviço pode ser escolhido sem nada antes, mas não durante uma remarcação: viraria um agendamento
     * novo, e o cliente ficaria com os dois horários sem perceber.
     */
    @Override
    public final boolean reconhece(MensagemRecebida mensagem, ContextoConversa contexto) {
        boolean podeEscolher = estado == EstadoConversa.ESCOLHENDO_SERVICO
                ? contexto.remarcandoId() == null : contexto.servicoId() != null;
        return podeEscolher && mensagem.valorDe(prefixo).isPresent();
    }

    @Override
    public final Passo apresentar(Atendimento atendimento, ContextoConversa contexto) {
        return mostrarPagina(atendimento, contexto, 0);
    }

    @Override
    public final Passo tratar(Atendimento atendimento, ContextoConversa contexto, MensagemRecebida mensagem) {
        var pagina = mensagem.valorDe(Acoes.PAGINA).map(EtapaDeLista::numero);
        if (pagina.isPresent()) {
            return mostrarPagina(atendimento, contexto, pagina.get());
        }
        var valor = mensagem.valorDe(prefixo).or(() -> peloTitulo(atendimento, contexto, mensagem));
        if (valor.isPresent()) {
            return escolher(atendimento, contexto, valor.get());
        }
        return Passo.irPara(estado, contexto, new Texto("Não entendi. Toque no botão abaixo e escolha uma opção, "
                + "ou digite *menu* para recomeçar."));
    }

    /** Quem digita "corte" em vez de abrir a lista também é atendido. */
    private Optional<String> peloTitulo(Atendimento atendimento, ContextoConversa contexto, MensagemRecebida mensagem) {
        if (!mensagem.digitada()) {
            return Optional.empty();
        }
        // Passa pelo mesmo corte de tamanho dos títulos, para um nome comprido digitado inteiro também valer.
        String digitado = Textos.normalizar(new Opcao(prefixo, mensagem.texto()).titulo());
        var iguais = opcoes(atendimento, contexto).stream()
                .filter(o -> !digitado.isEmpty() && Textos.normalizar(o.titulo()).equals(digitado))
                .map(o -> o.id().substring(prefixo.length() + 1))
                .toList();
        // Dois nomes podem ficar iguais depois do corte: nesse caso, melhor perguntar do que escolher errado.
        return iguais.size() == 1 ? Optional.of(iguais.getFirst()) : Optional.empty();
    }

    private Passo mostrarPagina(Atendimento atendimento, ContextoConversa contexto, int pagina) {
        var opcoes = opcoes(atendimento, contexto);
        return opcoes.isEmpty()
                ? semOpcoes(atendimento, contexto)
                : Passo.responder(estado, contexto, lista(contexto, paginar(opcoes, fixas(), pagina)));
    }

    static List<Opcao> paginar(List<Opcao> opcoes, List<Opcao> fixas, int pagina) {
        int espaco = Lista.MAXIMO - fixas.size();
        var linhas = new ArrayList<Opcao>();
        if (opcoes.size() <= espaco) {
            linhas.addAll(opcoes);
        } else {
            int porPagina = espaco - 1; // uma linha fica para o "Ver mais"
            int ultima = (opcoes.size() - 1) / porPagina;
            int atual = Math.clamp(pagina, 0, ultima);
            linhas.addAll(opcoes.subList(atual * porPagina, Math.min(opcoes.size(), (atual + 1) * porPagina)));
            linhas.add(atual == ultima
                    ? Acoes.com(Acoes.PAGINA, 0, "Voltar ao começo")
                    : Acoes.com(Acoes.PAGINA, atual + 1, "Ver mais opções"));
        }
        linhas.addAll(fixas);
        return linhas;
    }

    private static int numero(String valor) {
        try {
            return Integer.parseInt(valor);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
