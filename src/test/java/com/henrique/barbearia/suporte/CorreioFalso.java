package com.henrique.barbearia.suporte;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/** No lugar do servidor de e-mail. */
public class CorreioFalso extends JavaMailSenderImpl {

    private final List<SimpleMailMessage> enviados = new CopyOnWriteArrayList<>();
    private volatile boolean falhar;

    @Override
    public void send(SimpleMailMessage... mensagens) {
        if (falhar) {
            falhar = false;
            throw new MailSendException("falha provocada pelo teste");
        }
        enviados.addAll(List.of(mensagens));
    }

    public void falharNoProximoEnvio() {
        falhar = true;
    }

    public List<SimpleMailMessage> recebidosPor(String email) {
        return enviados.stream().filter(m -> m.getTo()[0].equals(email)).toList();
    }
}
