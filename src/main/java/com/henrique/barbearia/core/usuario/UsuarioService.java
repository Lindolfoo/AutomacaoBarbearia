package com.henrique.barbearia.core.usuario;

import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.shared.NaoEncontradoException;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UsuarioService {

    public static final int TAMANHO_MINIMO_SENHA = 8;
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");

    private final UsuarioRepository usuarios;
    private final PasswordEncoder codificador;
    private final Clock clock;
    /** Comparado quando o e-mail não existe, para o tempo de resposta não revelar quais e-mails são válidos. */
    private final String hashFalso;

    public UsuarioService(UsuarioRepository usuarios, PasswordEncoder codificador, Clock clock) {
        this.usuarios = usuarios;
        this.codificador = codificador;
        this.clock = clock;
        this.hashFalso = codificador.encode("senha-que-ninguem-usa");
    }

    @Transactional(readOnly = true)
    public Optional<Usuario> autenticar(String email, String senha) {
        var usuario = usuarios.buscarParaLogin(email.strip());
        boolean confere = codificador.matches(senha, usuario.map(Usuario::getSenhaHash).orElse(hashFalso));
        return confere ? usuario : Optional.empty();
    }

    /** Encerra todas as sessões, inclusive a atual: quem chama deve emitir um token novo. */
    @Transactional
    public Usuario trocarSenha(long usuarioId, String senhaAtual, String novaSenha) {
        var usuario = usuarios.findById(usuarioId).orElseThrow();
        if (!codificador.matches(senhaAtual, usuario.getSenhaHash())) {
            throw new RegraDeNegocioException("A senha atual não confere.");
        }
        usuario.trocarSenha(codificar(novaSenha), clock.instant());
        return usuario;
    }

    /** @return a marca anterior */
    @Transactional
    public Instant marcarAvisosVistos(long usuarioId, Instant agora) {
        var anterior = usuarios.findById(usuarioId).orElseThrow().getAvisosVistosEm();
        usuarios.marcarAvisosVistos(usuarioId, TenantContext.atual(), agora);
        return anterior;
    }

    @Transactional(readOnly = true)
    public Optional<String> emailDoProfissional(long profissionalId) {
        return usuarios.findByProfissionalId(profissionalId).map(Usuario::getEmail);
    }

    @Transactional
    public void criarAcesso(long profissionalId, String nome, String email, String senha) {
        String endereco = email.strip();
        if (endereco.length() > 180 || !EMAIL.matcher(endereco).matches()) {
            throw new RegraDeNegocioException("Confira o e-mail.");
        }
        if (usuarios.findByProfissionalId(profissionalId).isPresent()) {
            throw new RegraDeNegocioException("Esse profissional já tem acesso ao painel.");
        }
        if (usuarios.existeEmail(endereco)) {
            throw new RegraDeNegocioException("Esse e-mail já está em uso.");
        }
        usuarios.save(Usuario.doProfissional(profissionalId, nome, endereco, codificar(senha), clock.instant()));
    }

    /** Para quem provou ser o dono do e-mail pelo link recebido. */
    @Transactional
    public void redefinirSenha(long usuarioId, String novaSenha) {
        usuarios.findById(usuarioId).orElseThrow().trocarSenha(codificar(novaSenha), clock.instant());
    }

    /** O dono define uma senha nova para o barbeiro que esqueceu a dele. Derruba as sessões abertas. */
    @Transactional
    public void redefinirSenhaDoProfissional(long profissionalId, String novaSenha) {
        usuarios.findByProfissionalId(profissionalId)
                .orElseThrow(() -> new NaoEncontradoException("Esse profissional não tem acesso ao painel."))
                .trocarSenha(codificar(novaSenha), clock.instant());
    }

    /** Derruba na hora as sessões abertas: sem o usuário, o token deixa de valer. */
    @Transactional
    public void removerAcesso(long profissionalId) {
        usuarios.findByProfissionalId(profissionalId).ifPresent(usuarios::delete);
    }

    public String codificar(String senha) {
        // O BCrypt só considera os primeiros 72 bytes.
        if (senha.length() < TAMANHO_MINIMO_SENHA
                || senha.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new RegraDeNegocioException("A senha deve ter de 8 a 72 caracteres.");
        }
        return codificador.encode(senha);
    }
}
