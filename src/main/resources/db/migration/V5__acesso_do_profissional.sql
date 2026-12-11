-- Login de um barbeiro, ligado ao cadastro dele. Nulo = o dono.
ALTER TABLE usuario
    ADD COLUMN profissional_id BIGINT UNIQUE,
    ADD FOREIGN KEY (barbearia_id, profissional_id) REFERENCES profissional (barbearia_id, id);
