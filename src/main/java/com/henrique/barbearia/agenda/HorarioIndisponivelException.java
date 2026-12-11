package com.henrique.barbearia.agenda;

import com.henrique.barbearia.shared.RegraDeNegocioException;

public class HorarioIndisponivelException extends RegraDeNegocioException {

    public HorarioIndisponivelException() {
        super("Esse horário acabou de ser ocupado.");
    }
}
