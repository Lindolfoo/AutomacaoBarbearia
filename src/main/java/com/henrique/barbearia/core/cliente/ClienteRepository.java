package com.henrique.barbearia.core.cliente;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ClienteRepository extends JpaRepository<Cliente, Long> {

    /** As buscas travam o cliente: uma mensagem que chega durante a anonimização espera ela terminar. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Cliente> findByTelefone(String telefone);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Cliente> findByWhatsappUserId(String whatsappUserId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Cliente c where c.id = :id")
    Optional<Cliente> travar(long id);

    /** Duas primeiras mensagens simultâneas do mesmo número não geram cliente duplicado. */
    @Modifying
    @Query(value = """
            INSERT INTO cliente (barbearia_id, nome, telefone, whatsapp_user_id, criado_em)
            VALUES (:barbeariaId, :nome, :telefone, :whatsappUserId, :agora)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    void inserirSeNovo(long barbeariaId, String nome, String telefone, String whatsappUserId, Instant agora);

    @Query("""
            select c from Cliente c
            where c.anonimizado = false
              and (lower(c.nome) like lower(concat('%', :busca, '%')) or c.telefone like concat('%', :busca, '%'))
            order by c.nome
            """)
    List<Cliente> buscar(String busca, Limit limite);

    /** Marca o convite antes do envio: se o job rodar duas vezes, só uma execução consegue marcar. */
    @Modifying
    @Query("""
            update Cliente c set c.ultimoConviteEm = :agora
            where c.id = :id and c.barbeariaId = :barbeariaId and c.consentimentoMensagens = true
              and (c.ultimoConviteEm is null or c.ultimoConviteEm <= :limite)
            """)
    int reservarConvite(long id, long barbeariaId, Instant agora, Instant limite);

    @Modifying
    @Query("update Cliente c set c.ultimoConviteEm = :anterior where c.id = :id and c.barbeariaId = :barbeariaId")
    void devolverConvite(long id, long barbeariaId, Instant anterior);
}
