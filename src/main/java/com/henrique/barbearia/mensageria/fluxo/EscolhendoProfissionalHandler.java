package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.agenda.CatalogoService;
import com.henrique.barbearia.mensageria.conversa.ContextoConversa;
import com.henrique.barbearia.mensageria.conversa.EstadoConversa;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Lista;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Opcao;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Texto;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
class EscolhendoProfissionalHandler extends EtapaDeLista {

    private static final String QUALQUER_UM = "qualquer";

    private final CatalogoService catalogo;

    EscolhendoProfissionalHandler(CatalogoService catalogo) {
        super(EstadoConversa.ESCOLHENDO_PROFISSIONAL, Acoes.PROFISSIONAL);
        this.catalogo = catalogo;
    }

    @Override
    Lista lista(ContextoConversa contexto, List<Opcao> pagina) {
        return new Lista("Com quem você prefere?", "Ver profissionais", pagina);
    }

    @Override
    List<Opcao> opcoes(Atendimento a, ContextoConversa contexto) {
        var profissionais = catalogo.profissionaisQueFazem(contexto.servicoId());
        if (profissionais.isEmpty()) {
            return List.of();
        }
        var opcoes = new ArrayList<Opcao>();
        opcoes.add(new Opcao(Acoes.PROFISSIONAL + ":" + QUALQUER_UM, "Qualquer um", "Mais opções de horário"));
        profissionais.forEach(p -> opcoes.add(Acoes.com(Acoes.PROFISSIONAL, p.getId(), p.getNome())));
        return opcoes;
    }

    @Override
    Passo semOpcoes(Atendimento a, ContextoConversa contexto) {
        return Passo.menu("O agendamento por aqui ainda não está disponível. Fale com um atendente, por favor.");
    }

    @Override
    Passo escolher(Atendimento a, ContextoConversa contexto, String valor) {
        if (QUALQUER_UM.equals(valor)) {
            return Passo.irPara(EstadoConversa.ESCOLHENDO_DIA, contexto.comProfissional(null));
        }
        return catalogo.profissionaisQueFazem(contexto.servicoId()).stream().filter(p -> p.getId().toString().equals(valor)).findFirst()
                .map(p -> Passo.irPara(EstadoConversa.ESCOLHENDO_DIA, contexto.comProfissional(p.getId())))
                .orElseGet(() -> Passo.irPara(EstadoConversa.ESCOLHENDO_PROFISSIONAL, contexto,
                        new Texto("Esse profissional não está mais disponível.")));
    }
}
