package com.henrique.barbearia.shared;

/** Erro que o usuário pode resolver. A mensagem é exibida como está. */
public class RegraDeNegocioException extends RuntimeException {

    public RegraDeNegocioException(String mensagem) {
        super(mensagem);
    }
}
