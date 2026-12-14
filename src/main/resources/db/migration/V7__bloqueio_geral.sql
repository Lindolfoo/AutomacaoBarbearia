-- Bloqueio feito para todos os profissionais de uma vez (feriado, barbearia fechada): só o dono remove.
ALTER TABLE bloqueio_agenda ADD COLUMN geral BOOLEAN NOT NULL DEFAULT FALSE;
