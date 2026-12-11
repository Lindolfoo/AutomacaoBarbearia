package com.henrique.barbearia.suporte;

import com.henrique.barbearia.core.usuario.Usuario;

/**
 * Barbearia pronta para o teste: aberta de segunda a sábado, das 9h às 18h, com almoço do meio-dia às 13h.
 *
 * @param numero phone_number_id na Meta
 * @param corte  serviço de 30 minutos, R$ 35,00
 * @param barba  serviço de 60 minutos, R$ 25,00
 */
public record Loja(long id, String nome, String numero, long corte, long barba, long ana, long beto,
                   Usuario dono, Usuario barbeiro) {
}
