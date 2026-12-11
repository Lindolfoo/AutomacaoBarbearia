package com.henrique.barbearia.core.email;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class EmailService {

    private final JavaMailSender correio;
    private final EmailProperties propriedades;
    private final boolean temServidor;

    EmailService(JavaMailSender correio, EmailProperties propriedades, @Value("${spring.mail.host}") String servidor) {
        this.correio = correio;
        this.propriedades = propriedades;
        this.temServidor = !servidor.isBlank() && !propriedades.remetente().isBlank();
    }

    /** Falso = não oferecer na tela nada que dependa de e-mail. */
    public boolean disponivel() {
        return temServidor || propriedades.somenteNoLog();
    }

    /** @throws org.springframework.mail.MailException se o servidor recusar */
    public void enviar(String para, String assunto, String texto) {
        if (!temServidor) {
            if (propriedades.somenteNoLog()) {
                log.info("E-mail não enviado (ambiente local). {}\n{}", assunto, texto);
            }
            return;
        }
        var mensagem = new SimpleMailMessage();
        mensagem.setFrom(propriedades.remetente());
        mensagem.setTo(para);
        mensagem.setSubject(assunto);
        mensagem.setText(texto);
        correio.send(mensagem);
    }
}
