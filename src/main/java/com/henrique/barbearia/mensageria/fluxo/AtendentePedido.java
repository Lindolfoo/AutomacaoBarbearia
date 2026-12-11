package com.henrique.barbearia.mensageria.fluxo;

/** Um cliente pediu para falar com uma pessoa. */
record AtendentePedido(long barbeariaId, String cliente) {
}
