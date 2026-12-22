package com.henrique.barbearia.agenda;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AgendamentoRepository extends JpaRepository<Agendamento, Long> {

    record TotalPorStatus(StatusAgendamento status, long quantidade, BigDecimal valor) {
    }

    /** @param consentimento nulo = nunca perguntamos */
    record Sumido(long id, String nome, Instant ultimaVisita, Boolean consentimento, Instant ultimoConviteEm) {
    }

    record Ocupacao(long agendamentoId, long profissionalId, Instant inicio, Instant fim) {
    }

    @Query("""
            select a from Agendamento a join fetch a.cliente join fetch a.profissional join fetch a.servico
            where a.id = :id
            """)
    Optional<Agendamento> buscarCompleto(long id);

    /** Tudo que toca o período, inclusive o que começou antes dele. */
    @Query("""
            select a from Agendamento a join fetch a.cliente join fetch a.profissional join fetch a.servico
            where a.inicio < :ate and a.fim > :de and a.status <> com.henrique.barbearia.agenda.StatusAgendamento.CANCELADO
            order by a.inicio, a.id
            """)
    List<Agendamento> ativosNoPeriodo(Instant de, Instant ate);

    /** Projeção de propósito: lê sempre do banco, nunca uma entidade carregada antes da trava do profissional. */
    @Query("""
            select new com.henrique.barbearia.agenda.AgendamentoRepository$Ocupacao(a.id, a.profissional.id, a.inicio, a.fim)
            from Agendamento a
            where a.inicio < :ate and a.fim > :de and a.status <> com.henrique.barbearia.agenda.StatusAgendamento.CANCELADO
            """)
    List<Ocupacao> ocupacoes(Instant de, Instant ate);

    long countByProfissionalIdAndInicioAfterAndStatusIn(long profissionalId, Instant agora, Collection<StatusAgendamento> status);

    @Query("""
            select a from Agendamento a join fetch a.cliente join fetch a.profissional join fetch a.servico
            where a.cliente.id = :clienteId and a.inicio > :agora and a.status in :status
            order by a.inicio
            """)
    List<Agendamento> futurosDoCliente(long clienteId, Instant agora, Collection<StatusAgendamento> status);

    /** Do mais novo para o mais antigo, inclusive os futuros. */
    @Query("""
            select a from Agendamento a join fetch a.cliente join fetch a.profissional join fetch a.servico
            where a.cliente.id = :clienteId and a.status <> com.henrique.barbearia.agenda.StatusAgendamento.CANCELADO
            order by a.inicio desc
            """)
    List<Agendamento> doCliente(long clienteId, Limit limite);

    long countByClienteIdAndStatus(long clienteId, StatusAgendamento status);

    @Query("""
            select a from Agendamento a
            where a.profissional.id = :profissionalId and a.inicio > :agora
              and a.status in (com.henrique.barbearia.agenda.StatusAgendamento.AGENDADO,
                               com.henrique.barbearia.agenda.StatusAgendamento.CONFIRMADO)
            """)
    List<Agendamento> futurosDoProfissional(long profissionalId, Instant agora);

    @Query("""
            select a.inicio from Agendamento a
            where a.inicio >= :de and a.inicio < :ate and a.status = com.henrique.barbearia.agenda.StatusAgendamento.CONCLUIDO
            """)
    List<Instant> inicioDosConcluidos(Instant de, Instant ate);

    @Query("""
            select max(a.inicio) from Agendamento a
            where a.cliente.id = :clienteId and a.status = com.henrique.barbearia.agenda.StatusAgendamento.CONCLUIDO
            """)
    Instant ultimaVisita(long clienteId);

    @Query("""
            select new com.henrique.barbearia.agenda.AgendamentoRepository$TotalPorStatus(a.status, count(a), sum(a.preco))
            from Agendamento a where a.inicio >= :de and a.inicio < :ate group by a.status
            """)
    List<TotalPorStatus> totais(Instant de, Instant ate);

    @Query("""
            select a.id from Agendamento a
            where a.lembreteEnviado = false and a.lembrarEm <= :agora and a.inicio > :agora
              and a.status = com.henrique.barbearia.agenda.StatusAgendamento.AGENDADO
            order by a.inicio
            """)
    List<Long> comLembretePendente(Instant agora);

    /** Marca antes de enviar: devolve 1 só para quem conseguiu marcar, então o lembrete nunca sai duas vezes. */
    @Modifying
    @Query("""
            update Agendamento a set a.lembreteEnviado = true
            where a.id = :id and a.barbeariaId = :barbeariaId and a.lembreteEnviado = false
              and a.lembrarEm <= :agora and a.inicio > :agora
              and a.status = com.henrique.barbearia.agenda.StatusAgendamento.AGENDADO
            """)
    int reservarLembrete(long id, long barbeariaId, Instant agora);

    @Modifying
    @Query("update Agendamento a set a.lembreteEnviado = false where a.id = :id and a.barbeariaId = :barbeariaId")
    void devolverLembrete(long id, long barbeariaId);

    /** Ignora quem tem horário recente ou futuro, inclusive o que o dono ainda não deu baixa. */
    @Query("""
            select c.id from Cliente c
            where c.consentimentoMensagens = true and c.anonimizado = false and c.ultimaVisita < :visitaAntesDe
              and (c.ultimoConviteEm is null or c.ultimoConviteEm <= :conviteAntesDe)
              and not exists (select 1 from Agendamento a where a.cliente = c and a.inicio >= :visitaAntesDe
                              and a.status not in (com.henrique.barbearia.agenda.StatusAgendamento.CANCELADO,
                                                   com.henrique.barbearia.agenda.StatusAgendamento.FALTOU))
            order by c.id
            """)
    List<Long> clientesParaReativar(Instant visitaAntesDe, Instant conviteAntesDe);

    /** Os mesmos sumidos, com ou sem autorização para convite. Quem sumiu há menos tempo vem primeiro. */
    @Query("""
            select new com.henrique.barbearia.agenda.AgendamentoRepository$Sumido(
                c.id, c.nome, c.ultimaVisita, c.consentimentoMensagens, c.ultimoConviteEm)
            from Cliente c
            where c.anonimizado = false and c.ultimaVisita < :visitaAntesDe
              and not exists (select 1 from Agendamento a where a.cliente = c and a.inicio >= :visitaAntesDe
                              and a.status not in (com.henrique.barbearia.agenda.StatusAgendamento.CANCELADO,
                                                   com.henrique.barbearia.agenda.StatusAgendamento.FALTOU))
            order by c.ultimaVisita desc
            """)
    List<Sumido> sumidos(Instant visitaAntesDe, Limit limite);

    /** Usado só para recriar a demonstração. O histórico (evento_agenda) sai junto, por ON DELETE CASCADE. */
    @Modifying(flushAutomatically = true)
    @Query("delete from Agendamento a where a.cliente.id in :clienteIds")
    int apagarDosClientes(Collection<Long> clienteIds);
}
