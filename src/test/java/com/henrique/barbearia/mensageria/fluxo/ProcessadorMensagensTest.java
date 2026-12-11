package com.henrique.barbearia.mensageria.fluxo;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.henrique.barbearia.core.barbearia.Barbearia;
import com.henrique.barbearia.core.barbearia.BarbeariaRepository;
import com.henrique.barbearia.mensageria.envio.EnvioMensagensService;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Texto;
import com.henrique.barbearia.mensageria.fluxo.AtendimentoService.Resposta;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;

/** O painel muda o mesmo horário enquanto o cliente toca num botão. */
class ProcessadorMensagensTest {

    private static final MensagemRecebida CANCELAR =
            new MensagemRecebida("numero", "wamid.1", "5511900000000", null, "Caio", "Cancelar", "cancelar:1");

    private final BarbeariaRepository barbearias = mock();
    private final AtendimentoService atendimento = mock();
    private final EnvioMensagensService envio = mock();
    private final ProcessadorMensagens processador =
            new ProcessadorMensagens(barbearias, atendimento, envio, mock(), mock());

    @BeforeEach
    void criarBarbearia() {
        Barbearia barbearia = mock();
        when(barbearia.getId()).thenReturn(1L);
        when(barbearias.findByWhatsappPhoneNumberIdAndAtivoTrue("numero")).thenReturn(Optional.of(barbearia));
    }

    @Test
    void repeteUmaVezEOClienteRecebeResposta() {
        var resposta = new Texto("Seu horário foi cancelado.");
        when(atendimento.atender(CANCELAR)).thenThrow(new OptimisticLockingFailureException("alterado"))
                .thenReturn(new Resposta(7, List.of(resposta)));
        processador.processar(CANCELAR);
        verify(envio).enviar(7, resposta);
    }

    @Test
    void naoRepeteParaSempre() {
        when(atendimento.atender(CANCELAR)).thenThrow(new OptimisticLockingFailureException("alterado"));
        processador.processar(CANCELAR);
        verify(atendimento, times(2)).atender(CANCELAR);
        verifyNoInteractions(envio);
    }
}
