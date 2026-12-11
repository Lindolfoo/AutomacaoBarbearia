package com.henrique.barbearia.mensageria.fluxo;

import com.henrique.barbearia.agenda.CatalogoService;
import com.henrique.barbearia.mensageria.conversa.ContextoConversa;
import com.henrique.barbearia.mensageria.conversa.EstadoConversa;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Lista;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Opcao;
import com.henrique.barbearia.mensageria.envio.MensagemSaida.Texto;
import com.henrique.barbearia.shared.Formatos;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
class EscolhendoServicoHandler extends EtapaDeLista {

    private final CatalogoService catalogo;

    EscolhendoServicoHandler(CatalogoService catalogo) {
        super(EstadoConversa.ESCOLHENDO_SERVICO, Acoes.SERVICO);
        this.catalogo = catalogo;
    }

    @Override
    Lista lista(ContextoConversa contexto, List<Opcao> pagina) {
        return new Lista("Qual serviço você quer fazer?", "Ver serviços", pagina);
    }

    @Override
    List<Opcao> opcoes(Atendimento a, ContextoConversa contexto) {
        return catalogo.servicosOferecidos().stream()
                .map(s -> new Opcao(Acoes.SERVICO + ":" + s.getId(), s.getNome(),
                        s.getDuracaoMin() + " min · " + Formatos.reais(s.getPreco())))
                .toList();
    }

    @Override
    Passo semOpcoes(Atendimento a, ContextoConversa contexto) {
        return Passo.menu("O agendamento por aqui ainda não está disponível. Fale com um atendente, por favor.");
    }

    @Override
    Passo escolher(Atendimento a, ContextoConversa contexto, String valor) {
        var servico = catalogo.servicosOferecidos().stream().filter(s -> s.getId().toString().equals(valor)).findFirst();
        if (servico.isEmpty()) {
            return Passo.irPara(EstadoConversa.ESCOLHENDO_SERVICO, contexto,
                    new Texto("Esse serviço não está mais disponível."));
        }
        var novo = contexto.comServico(servico.get().getId());
        var profissionais = catalogo.profissionaisQueFazem(servico.get().getId());
        // Com um só profissional não há o que perguntar.
        return profissionais.size() == 1
                ? Passo.irPara(EstadoConversa.ESCOLHENDO_DIA, novo.comProfissional(profissionais.getFirst().getId()))
                : Passo.irPara(EstadoConversa.ESCOLHENDO_PROFISSIONAL, novo);
    }
}
