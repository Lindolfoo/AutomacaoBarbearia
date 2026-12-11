package com.henrique.barbearia.mensageria.conversa;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ConversaRepository extends JpaRepository<Conversa, Long> {

    @Query("select c from Conversa c join fetch c.cliente where c.cliente.id = :clienteId")
    Optional<Conversa> doCliente(long clienteId);

    /** Duas mensagens seguidas do mesmo cliente são tratadas uma de cada vez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Conversa c where c.cliente.id = :clienteId")
    Optional<Conversa> travarDoCliente(long clienteId);

    @Modifying
    @Query(value = """
            INSERT INTO conversa (barbearia_id, cliente_id, estado_atual, atualizada_em)
            VALUES (:barbeariaId, :clienteId, 'INICIO', :agora)
            ON CONFLICT (cliente_id) DO NOTHING
            """, nativeQuery = true)
    void inserirSeNova(long barbeariaId, long clienteId, Instant agora);

    @Query("select c from Conversa c join fetch c.cliente order by c.pausadaParaHumano desc, c.atualizadaEm desc")
    List<Conversa> recentes(Limit limite);

    @Query("select c from Conversa c join fetch c.cliente where c.id = :id")
    Optional<Conversa> buscarComCliente(long id);

    long countByPausadaParaHumanoTrue();

    @Modifying
    @Query("""
            update Conversa c set c.pausadaParaHumano = false
            where c.pausadaParaHumano = true and c.barbeariaId = :barbeariaId and c.atualizadaEm < :paradaAntesDe
            """)
    int retomarParadas(long barbeariaId, Instant paradaAntesDe);

    @Modifying
    @Query("update Conversa c set c.atualizadaEm = :agora where c.id = :id and c.barbeariaId = :barbeariaId")
    void registrarAtividade(long id, long barbeariaId, Instant agora);
}
