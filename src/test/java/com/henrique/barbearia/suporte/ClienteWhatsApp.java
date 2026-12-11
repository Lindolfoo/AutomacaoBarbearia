package com.henrique.barbearia.suporte;

import static org.assertj.core.api.Assertions.assertThat;

import com.henrique.barbearia.mensageria.envio.MensagemSaida;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Opcao;
import com.henrique.barbearia.mensageria.fluxo.MensagemRecebida;
import com.henrique.barbearia.mensageria.fluxo.ProcessadorMensagens;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/** Conversa com o robô como o cliente faz: digita ou toca numa opção que recebeu. */
public class ClienteWhatsApp {

    private final Loja loja;
    private final String telefone;
    private final String nome;
    private final ProcessadorMensagens processador;
    private final ProvedorFalso provedor;

    ClienteWhatsApp(Loja loja, String telefone, String nome, ProcessadorMensagens processador, ProvedorFalso provedor) {
        this.loja = loja;
        this.telefone = telefone;
        this.nome = nome;
        this.processador = processador;
        this.provedor = provedor;
    }

    public String telefone() {
        return telefone;
    }

    /** @return o que o robô respondeu, inclusive os avisos assíncronos */
    public List<MensagemSaida> digita(String texto) {
        return mandar(texto, null);
    }

    /** Toca numa opção da última mensagem com botões ou lista. */
    public List<MensagemSaida> toca(String titulo) {
        var opcao = opcoesNaTela().stream().filter(o -> o.titulo().equals(titulo)).findFirst();
        assertThat(opcao).as("opção '%s' entre %s", titulo, titulosNaTela()).isPresent();
        return mandar(titulo, opcao.get().id());
    }

    /** Toca num botão antigo ou inexistente na tela atual. */
    public List<MensagemSaida> tocaNoId(String acao) {
        return mandar("botão", acao);
    }

    public void toca(String primeiro, String... seguintes) {
        toca(primeiro);
        for (String titulo : seguintes) {
            toca(titulo);
        }
    }

    public List<Opcao> opcoesNaTela() {
        return recebidas().reversed().stream().map(ProvedorFalso::opcoes).filter(o -> !o.isEmpty())
                .findFirst().orElse(List.of());
    }

    public List<String> titulosNaTela() {
        return opcoesNaTela().stream().map(Opcao::titulo).toList();
    }

    public List<MensagemSaida> recebidas() {
        return provedor.recebidasPor(loja, telefone);
    }

    public static String texto(List<MensagemSaida> mensagens) {
        return mensagens.stream().map(MensagemSaida::resumo).collect(Collectors.joining("\n---\n"));
    }

    private List<MensagemSaida> mandar(String texto, String acao) {
        int antes = recebidas().size();
        processador.processar(new MensagemRecebida(loja.numero(), "wamid.in." + UUID.randomUUID(), telefone, null,
                nome, texto, acao));
        BaseDeIntegracao.aguardarProcessamento();
        var todas = recebidas();
        return todas.subList(antes, todas.size());
    }
}
