package com.henrique.barbearia.core.usuario;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    /**
     * Nativa de propósito: no login ainda não existe tenant, e o filtro esconderia todos os usuários.
     * É o próprio usuário encontrado que define a barbearia da sessão.
     */
    @Query(value = """
            SELECT u.* FROM usuario u JOIN barbearia b ON b.id = u.barbearia_id
            WHERE lower(u.email) = lower(:email) AND b.ativo
            """, nativeQuery = true)
    Optional<Usuario> buscarParaLogin(String email);

    /** Para renovar a sessão: falha se o usuário foi removido ou a barbearia desativada. */
    @Query("""
            select u from Usuario u join Barbearia b on b.id = u.barbeariaId
            where u.id = :id and u.barbeariaId = :barbeariaId and b.ativo = true
            """)
    Optional<Usuario> buscarAtivo(long id, long barbeariaId);

    /** Conferido a cada requisição: trocar a senha ou desativar a barbearia derruba as sessões na hora. */
    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM usuario u JOIN barbearia b ON b.id = u.barbearia_id
                           WHERE u.id = :id AND u.barbearia_id = :barbeariaId AND b.ativo
                             AND u.senha_alterada_em <= :tokenEmitidoEm)
            """, nativeQuery = true)
    boolean sessaoValida(long id, long barbeariaId, Instant tokenEmitidoEm);

    /** Só esta coluna: regravar a entidade inteira desfaria uma troca de senha feita ao mesmo tempo. */
    @Modifying
    @Query("update Usuario u set u.avisosVistosEm = :agora where u.id = :id and u.barbeariaId = :barbeariaId")
    void marcarAvisosVistos(long id, long barbeariaId, Instant agora);

    Optional<Usuario> findByProfissionalId(long profissionalId);

    /** Em todas as barbearias, por isso nativa. */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM usuario WHERE lower(email) = lower(:email))", nativeQuery = true)
    boolean existeEmail(String email);
}
