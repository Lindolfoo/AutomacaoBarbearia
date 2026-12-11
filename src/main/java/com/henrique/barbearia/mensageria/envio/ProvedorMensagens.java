package com.henrique.barbearia.mensageria.envio;

/** Quem de fato entrega a mensagem: a Graph API, o simulador local ou uma versão falsa nos testes. */
public interface ProvedorMensagens {

    /**
     * @param remetente phone_number_id da barbearia
     * @param telefone  preferido quando conhecido; pode ser nulo
     * @param whatsappUserId usado quando não há telefone; pode ser nulo
     */
    record Destino(String remetente, String telefone, String whatsappUserId) {
    }

    /** @return id da mensagem no WhatsApp */
    String enviar(Destino destino, MensagemSaida mensagem) throws EnvioFalhouException;
}
