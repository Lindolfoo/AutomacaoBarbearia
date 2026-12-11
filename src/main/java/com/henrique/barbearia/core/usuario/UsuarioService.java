package com.henrique.barbearia.core.usuario;

import com.henrique.barbearia.shared.RegraDeNegocioException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UsuarioService {

    public static final int TAMANHO_MINIMO_SENHA = 8;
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

    public String codificar(String senha) {
        // O BCrypt só considera os primeiros 72 bytes.
        if (senha.length() < TAMANHO_MINIMO_SENHA
                || senha.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new RegraDeNegocioException("A senha deve ter de 8 a 72 caracteres.");
        }
        return codificador.encode(senha);
    }
}
