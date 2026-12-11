package com.henrique.barbearia.mensageria.fluxo;

import java.util.Optional;

/**
 * Mensagem do cliente, já sem o formato da Meta.
 *
 * @param phoneNumberId  número que recebeu; define a barbearia
 * @param telefone       pode ser nulo se o cliente usa nome de usuário
 * @param whatsappUserId pode ser nulo em mensagens no formato antigo
 * @param texto          o que foi digitado ou o título do botão tocado
 * @param acao           id do botão ou da linha da lista; nulo quando o cliente digitou
 */
public record MensagemRecebida(String phoneNumberId, String whatsappMessageId, String telefone,
                               String whatsappUserId, String nomePerfil, String texto, String acao) {

    /** Valor de uma ação no formato {@code prefixo:valor}. */
    public Optional<String> valorDe(String prefixo) {
        return acao != null && acao.startsWith(prefixo + ":")
                ? Optional.of(acao.substring(prefixo.length() + 1)) : Optional.empty();
    }

    public boolean digitada() {
        return acao == null;
    }
}
