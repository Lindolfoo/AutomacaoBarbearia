-- Horário e profissional no momento do evento: se o cliente mudar de novo, o aviso antigo continua contando o que
-- aconteceu. O anterior só existe quando a mudança troca de profissional, para quem perdeu o horário também saber.
ALTER TABLE evento_agenda
    ADD COLUMN horario                  TIMESTAMPTZ,
    ADD COLUMN profissional_id          BIGINT,
    ADD COLUMN profissional_anterior_id BIGINT,
    ADD FOREIGN KEY (barbearia_id, profissional_id) REFERENCES profissional (barbearia_id, id),
    ADD FOREIGN KEY (barbearia_id, profissional_anterior_id) REFERENCES profissional (barbearia_id, id);
UPDATE evento_agenda e SET horario = a.inicio, profissional_id = a.profissional_id
FROM agendamento a WHERE a.id = e.agendamento_id;
ALTER TABLE evento_agenda ALTER COLUMN horario SET NOT NULL, ALTER COLUMN profissional_id SET NOT NULL;

-- Até quando a pessoa já viu os avisos. O que vier depois aparece como novo.
ALTER TABLE usuario ADD COLUMN avisos_vistos_em TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE usuario ALTER COLUMN avisos_vistos_em DROP DEFAULT;

-- Avisar também no WhatsApp do dono. Desligado por padrão porque cada aviso é uma mensagem paga.
ALTER TABLE barbearia ADD COLUMN avisar_agenda BOOLEAN NOT NULL DEFAULT FALSE;
