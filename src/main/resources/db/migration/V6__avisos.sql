-- Horário no momento do evento: se o cliente mudar de novo, o aviso antigo continua contando o que aconteceu.
ALTER TABLE evento_agenda ADD COLUMN horario TIMESTAMPTZ;
UPDATE evento_agenda e SET horario = a.inicio FROM agendamento a WHERE a.id = e.agendamento_id;
ALTER TABLE evento_agenda ALTER COLUMN horario SET NOT NULL;

-- Até quando a pessoa já viu os avisos. O que vier depois aparece como novo.
ALTER TABLE usuario ADD COLUMN avisos_vistos_em TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE usuario ALTER COLUMN avisos_vistos_em DROP DEFAULT;

-- Avisar também no WhatsApp do dono. Desligado por padrão porque cada aviso é uma mensagem paga.
ALTER TABLE barbearia ADD COLUMN avisar_agenda BOOLEAN NOT NULL DEFAULT FALSE;
