package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.mensageria.envio.MensagemSaida.Botoes;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Opcao;

/**
 * Ids dos botões e listas, no formato {@code prefixo:valor}. São autossuficientes porque o cliente pode tocar
 * num botão antigo a qualquer momento, com a conversa em outra etapa.
 */
public final class Acoes {

    public static final String MENU = "menu";
    public static final String SERVICO = "servico";
    public static final String PROFISSIONAL = "profissional";
    public static final String DIA = "dia";
    public static final String HORARIO = "horario";
    /** Próxima página da lista atual. */
    public static final String PAGINA = "pagina";
    public static final String VER_AGENDAMENTO = "agendamento";
    public static final String CONFIRMAR = "confirmar";
    public static final String CANCELAR = "cancelar";
    public static final String REMARCAR = "remarcar";
    public static final String CONSENTIMENTO = "consentimento";

    public static final Opcao AGENDAR = new Opcao(MENU + ":agendar", "Agendar horário");
    public static final Opcao MEUS_HORARIOS = new Opcao(MENU + ":meus", "Meus horários");
    public static final Opcao ATENDENTE = new Opcao(MENU + ":atendente", "Falar com atendente");
    public static final Opcao VOLTAR = new Opcao(MENU + ":inicio", "Voltar ao menu");
    public static final Opcao PARAR_CONVITES = new Opcao(CONSENTIMENTO + ":nao", "PARAR");

    private Acoes() {
    }

    public static Opcao com(String prefixo, Object valor, String titulo) {
        return new Opcao(prefixo + ":" + valor, titulo);
    }

    static Botoes menu(String texto) {
        return new Botoes(texto, AGENDAR, MEUS_HORARIOS, ATENDENTE);
    }
}
