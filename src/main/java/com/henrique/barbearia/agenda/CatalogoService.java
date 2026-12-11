package com.henrique.barbearia.agenda;

import com.henrique.barbearia.shared.NaoEncontradoException;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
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
    private final AgendamentoRepository agendamentos;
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

    /** @return quantos horários futuros ele ainda tem; desativar não os cancela */
    public long alterarProfissional(long id, String nome, boolean ativo) {
        profissionais.findById(id).orElseThrow(() -> new NaoEncontradoException("Profissional não encontrado."))
                .alterar(nome, ativo);
        return agendamentos.countByProfissionalIdAndInicioAfterAndStatusIn(
                id, clock.instant(), StatusAgendamento.PENDENTES);
    }
}
