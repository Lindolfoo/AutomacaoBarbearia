package com.henrique.barbearia.api;

import com.henrique.barbearia.core.seguranca.TokenService;
import com.henrique.barbearia.core.usuario.UsuarioService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Autenticação")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
class AutenticacaoController {

    record Login(@NotBlank String email, @NotBlank String senha) {
    }

    record Token(String token) {
    }

    private final UsuarioService usuarios;
    private final TokenService tokens;

    @PostMapping("/login")
    ResponseEntity<Token> entrar(@Valid @RequestBody Login login) {
        return usuarios.autenticar(login.email(), login.senha())
                .map(u -> ResponseEntity.ok(new Token(tokens.gerar(u))))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
    }
}
