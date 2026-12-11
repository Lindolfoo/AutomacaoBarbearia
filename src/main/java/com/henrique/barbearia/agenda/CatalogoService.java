package com.henrique.barbearia.agenda;

import com.henrique.barbearia.core.usuario.UsuarioService;
import com.henrique.barbearia.shared.NaoEncontradoException;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cadastro de serviços e profissionais. Nada é apagado: o histórico depende deles, então só desativa. */
@Service
@RequiredArgsConstructor
@Transactional
public class CatalogoService {

    private final ServicoRepository servicos;
    private final ProfissionalRepository profissionais;
    private final ServicoRecusadoRepository recusados;
    private final AgendamentoRepository agendamentos;
    private final UsuarioService usuarios;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<Servico> servicos() {
        return servicos.findAllByOrderByAtivoDescIdAsc();
    }

    @Transactional(readOnly = true)
    public List<Servico> servicosAtivos() {
        return servicos.findByAtivoTrueOrderById();
    }

    @Transactional(readOnly = true)
    public List<Profissional> profissionais() {
        return profissionais.findAllByOrderByAtivoDescIdAsc();
    }

    @Transactional(readOnly = true)
    public Profissional profissional(long id) {
        return profissionais.findById(id).orElseThrow(() -> new NaoEncontradoException("Profissional não encontrado."));
    }

    @Transactional(readOnly = true)
    public List<Profissional> profissionaisAtivos() {
        return profissionais.findByAtivoTrueOrderById();
    }

    /** Serviços ativos que pelo menos um profissional ativo faz. */
    @Transactional(readOnly = true)
    public List<Servico> servicosOferecidos() {
        return servicosAtivos().stream().filter(s -> !profissionaisQueFazem(s.getId()).isEmpty()).toList();
    }

    @Transactional(readOnly = true)
    public List<Profissional> profissionaisQueFazem(long servicoId) {
        var naoFazem = recusados.profissionaisQueNaoFazem(servicoId);
        return profissionaisAtivos().stream().filter(p -> !naoFazem.contains(p.getId())).toList();
    }

    /** Ids dos serviços ativos que o profissional faz. */
    @Transactional(readOnly = true)
    public Set<Long> servicosDoProfissional(long id) {
        var naoFaz = recusados.findByProfissionalId(id).stream().map(ServicoRecusado::getServicoId).toList();
        return servicosAtivos().stream().map(Servico::getId).filter(s -> !naoFaz.contains(s)).collect(Collectors.toSet());
    }

    /** Os horários já marcados continuam valendo. Só mexe nos serviços ativos, que são os que o dono vê na tela. */
    public void definirServicosDoProfissional(long id, Set<Long> faz) {
        profissional(id);
        var ativos = servicosAtivos().stream().map(Servico::getId).toList();
        if (ativos.stream().noneMatch(faz::contains)) {
            throw new RegraDeNegocioException("Escolha pelo menos um serviço. Para tirar o profissional da agenda, desative-o.");
        }
        recusados.deleteAll(recusados.findByProfissionalId(id).stream().filter(r -> ativos.contains(r.getServicoId())).toList());
        recusados.flush();
        ativos.stream().filter(s -> !faz.contains(s)).forEach(s -> recusados.save(new ServicoRecusado(id, s)));
    }

    public void criarServico(String nome, int duracaoMin, BigDecimal preco) {
        servicos.save(new Servico(nome, duracaoMin, preco));
    }

    public void alterarServico(long id, String nome, int duracaoMin, BigDecimal preco, boolean ativo) {
        servicos.findById(id).orElseThrow(() -> new NaoEncontradoException("Serviço não encontrado."))
                .alterar(nome, duracaoMin, preco, ativo);
    }

    public Profissional criarProfissional(String nome) {
        return profissionais.save(new Profissional(nome));
    }

    /**
     * Desativar também tira o acesso dele ao painel.
     *
     * @return quantos horários futuros ele ainda tem; desativar não os cancela
     */
    public long alterarProfissional(long id, String nome, boolean ativo) {
        profissionais.findById(id).orElseThrow(() -> new NaoEncontradoException("Profissional não encontrado."))
                .alterar(nome, ativo);
        if (!ativo) {
            usuarios.removerAcesso(id);
        }
        return agendamentos.countByProfissionalIdAndInicioAfterAndStatusIn(
                id, clock.instant(), StatusAgendamento.PENDENTES);
    }
}
