package com.henrique.barbearia.mensageria.conversa;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface MensagemRepository extends JpaRepository<Mensagem, Long> {

    /** Devolve 0 se a mensagem já foi recebida: a Meta reenvia o mesmo webhook quando fica em dúvida. */
    @Modifying
    @Query(value = """
            INSERT INTO mensagem (barbearia_id, conversa_id, direcao, conteudo, whatsapp_message_id, enviada_em, status)
            VALUES (:barbeariaId, :conversaId, 'ENTRADA', :conteudo, :whatsappId, :agora, 'RECEBIDA')
            ON CONFLICT (whatsapp_message_id) DO NOTHING
            """, nativeQuery = true)
    int registrarRecebida(long barbeariaId, long conversaId, String conteudo, String whatsappId, Instant agora);

    /** Um só comando: avisos simultâneos da mesma mensagem não fazem o status voltar atrás. */
    @Modifying
    @Query("""
            update Mensagem m set m.status = :novo
            where m.whatsappMessageId = :whatsappId and m.barbeariaId = :barbeariaId and m.status in :anteriores
              and m.direcao = com.henrique.barbearia.mensageria.conversa.Mensagem$Direcao.SAIDA
            """)
    void avancarStatus(String whatsappId, long barbeariaId, Mensagem.Status novo, Set<Mensagem.Status> anteriores);

    List<Mensagem> findByConversaIdOrderByIdDesc(long conversaId, Limit limite);

    @Modifying
    @Query("delete from Mensagem m where m.conversaId = :conversaId and m.barbeariaId = :barbeariaId")
    void apagarDaConversa(long conversaId, long barbeariaId);
}
