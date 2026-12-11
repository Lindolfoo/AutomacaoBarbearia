package com.henrique.barbearia.core.seguranca;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.henrique.barbearia.core.email.EmailService;
import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.core.usuario.Usuario;
import com.henrique.barbearia.core.usuario.UsuarioRepository;
import com.henrique.barbearia.core.usuario.UsuarioService;
import com.henrique.barbearia.shared.ConfiguracaoGeral;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * "Esqueci minha senha". O link leva um token assinado, sem nada guardado no banco: ele carrega a data da última
 * troca de senha, então deixa de valer assim que for usado.
 */
@Slf4j
@Service
public class RecuperacaoSenhaService {

    static final Duration VALIDADE = Duration.ofMinutes(30);
    private static final Duration ENTRE_PEDIDOS = Duration.ofMinutes(5);
    private static final String VERSAO_DA_SENHA = "senha";

    private final UsuarioRepository usuarios;
    private final UsuarioService usuarioService;
    private final EmailService email;
    private final TransactionOperations transacao;
    private final Clock clock;
    private final String urlPublica;
    private final JwtEncoder codificador;
    private final JwtDecoder decodificador;
    /** Quem já recebeu o link há pouco: impede usar a tela para encher a caixa de alguém. */
    private final Cache<Long, Boolean> pedidosRecentes =
            Caffeine.newBuilder().expireAfterWrite(ENTRE_PEDIDOS).maximumSize(10_000).build();

    RecuperacaoSenhaService(UsuarioRepository usuarios, UsuarioService usuarioService, EmailService email,
                            TransactionOperations transacao, Clock clock, SegurancaProperties propriedades,
                            @Value("${app.url-publica}") String urlPublica) {
        this.usuarios = usuarios;
        this.usuarioService = usuarioService;
        this.email = email;
        this.transacao = transacao;
        this.clock = clock;
        this.urlPublica = urlPublica.replaceAll("/+$", "");
        var chave = chave(propriedades);
        this.codificador = new NimbusJwtEncoder(new ImmutableSecret<>(chave));
        var validade = new JwtTimestampValidator(Duration.ZERO);
        validade.setClock(clock);
        var nimbus = NimbusJwtDecoder.withSecretKey(chave).macAlgorithm(MacAlgorithm.HS256).build();
        nimbus.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validade));
        this.decodificador = nimbus;
    }

    /** Em outra thread: quem pede recebe a mesma resposta, no mesmo tempo, exista ou não o e-mail. */
    @Async(ConfiguracaoGeral.EXECUTOR_AVISOS)
    public void enviarLink(String endereco) {
        var usuario = usuarios.buscarParaLogin(endereco.strip()).orElse(null);
        if (usuario == null || pedidosRecentes.asMap().putIfAbsent(usuario.getId(), true) != null) {
            return;
        }
        try {
            email.enviar(usuario.getEmail(), "Nova senha do painel", "Oi, " + usuario.getNome() + "!\n\n"
                    + "Recebemos um pedido para trocar a sua senha do painel da barbearia. Para criar uma nova, "
                    + "abra este link em até " + VALIDADE.toMinutes() + " minutos:\n\n"
                    + urlPublica + "/nova-senha?token=" + gerar(usuario)
                    + "\n\nSe não foi você, ignore este e-mail. Sua senha continua a mesma.\n");
        } catch (MailException e) {
            pedidosRecentes.invalidate(usuario.getId());
            // Sem a mensagem do erro: ela costuma trazer o endereço.
            log.error("E-mail de nova senha do usuário {} não enviado: {}", usuario.getId(), e.getClass().getSimpleName());
        }
    }

    public boolean valido(String token) {
        return usuarioDo(token).isPresent();
    }

    /** Derruba as sessões abertas e o próprio link. */
    public void redefinir(String token, String novaSenha) {
        var usuario = usuarioDo(token).orElseThrow(
                () -> new RegraDeNegocioException("Este link não vale mais. Peça outro em Esqueci minha senha."));
        TenantContext.executarComo(usuario.getBarbeariaId(), () ->
                transacao.executeWithoutResult(t -> usuarioService.redefinirSenha(usuario.getId(), novaSenha)));
    }

    private String gerar(Usuario usuario) {
        var agora = clock.instant();
        var dados = JwtClaimsSet.builder()
                .subject(usuario.getId().toString())
                .issuedAt(agora)
                .expiresAt(agora.plus(VALIDADE))
                .claim(UsuarioLogado.BARBEARIA, usuario.getBarbeariaId())
                .claim(VERSAO_DA_SENHA, usuario.getSenhaAlteradaEm().getEpochSecond())
                .build();
        return codificador.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), dados)).getTokenValue();
    }

    private Optional<Usuario> usuarioDo(String token) {
        Jwt lido;
        try {
            lido = decodificador.decode(token);
        } catch (JwtException e) {
            return Optional.empty();
        }
        long barbeariaId = ((Number) lido.getClaim(UsuarioLogado.BARBEARIA)).longValue();
        long versao = ((Number) lido.getClaim(VERSAO_DA_SENHA)).longValue();
        return TenantContext.executarComo(barbeariaId,
                        () -> usuarios.buscarAtivo(Long.parseLong(lido.getSubject()), barbeariaId))
                .filter(u -> u.getSenhaAlteradaEm().getEpochSecond() == versao);
    }

    /** Derivada, e não a mesma do login: um link de nova senha nunca serve como sessão, nem o contrário. */
    private static SecretKeySpec chave(SegurancaProperties propriedades) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(propriedades.jwtSegredo().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return new SecretKeySpec(mac.doFinal("nova-senha".getBytes(StandardCharsets.UTF_8)), "HmacSHA256");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
