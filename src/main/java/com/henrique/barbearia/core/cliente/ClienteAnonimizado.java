package com.henrique.barbearia.core.cliente;

/** Publicado dentro da transação de anonimização, para os outros módulos apagarem o que guardam do cliente. */
public record ClienteAnonimizado(long clienteId) {
}
