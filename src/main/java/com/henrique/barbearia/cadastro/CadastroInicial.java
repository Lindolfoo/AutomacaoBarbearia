package com.henrique.barbearia.cadastro;

import com.henrique.barbearia.agenda.CatalogoService;
import com.henrique.barbearia.core.barbearia.Barbearia;
import com.henrique.barbearia.core.barbearia.BarbeariaRepository;
import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.barbearia.BarbeariaService.DiaDeFuncionamento;
import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.core.usuario.Papel;
import com.henrique.barbearia.core.usuario.Usuario;
import com.henrique.barbearia.core.usuario.UsuarioRepository;
import com.henrique.barbearia.core.usuario.UsuarioService;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Cria uma barbearia e o usuário dono a partir das variáveis {@code CADASTRO_*}, se o e-mail ainda não existir.
 * Para cadastrar outra barbearia, troque as variáveis e reinicie.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CadastroInicial implements ApplicationRunner {

    private final CadastroInicialProperties dados;
    private final BarbeariaRepository barbearias;
    private final BarbeariaService barbeariaService;
    private final UsuarioRepository usuarios;
    private final UsuarioService usuarioService;
    private final CatalogoService catalogo;
    private final TransactionOperations transacao;
    private final Clock clock;

    @Override
    public void run(ApplicationArguments args) {
        if (!dados.informado()) {
            return;
        }
        if (usuarios.existeEmail(dados.email())) {
            if (barbearias.findByWhatsappPhoneNumberIdAndAtivoTrue(dados.phoneNumberId()).isEmpty()) {
                log.warn("Cadastro inicial ignorado: o e-mail de CADASTRO_EMAIL já é usado em outra barbearia. Use outro.");
            }
            return;
        }
        for (String valor : new String[] {dados.barbearia(), dados.telefone(), dados.endereco(), dados.phoneNumberId()}) {
            if (valor == null || valor.isBlank()) {
                throw new IllegalStateException("Cadastro inicial incompleto: preencha todas as variáveis CADASTRO_*");
            }
        }
        // Tudo ou nada; o tenant só existe depois que a barbearia ganha um id.
        transacao.executeWithoutResult(t -> {
            String logo = dados.logo() == null || dados.logo().isBlank() ? null : dados.logo();
            long id = barbearias.saveAndFlush(new Barbearia(dados.barbearia(), dados.telefone(), dados.phoneNumberId(),
                    dados.endereco(), logo)).getId();
            TenantContext.executarComo(id, this::cadastrarConteudo);
            log.info("Barbearia {} criada pelo cadastro inicial", id);
        });
    }

    private void cadastrarConteudo() {
        usuarios.save(new Usuario(dados.nomeDono(), dados.email(), usuarioService.codificar(dados.senha()), Papel.DONO,
                clock.instant()));
        // Segunda a sábado, das 9h às 19h: ponto de partida para o dono ajustar no painel.
        barbeariaService.alterarFuncionamento(Arrays.stream(DayOfWeek.values())
                .map(dia -> new DiaDeFuncionamento(dia, dia != DayOfWeek.SUNDAY,
                        LocalTime.of(9, 0), LocalTime.of(19, 0), null, null))
                .toList());
        dados.profissionais().forEach(catalogo::criarProfissional);
        dados.servicos().forEach(s -> catalogo.criarServico(s.nome(), s.duracaoMin(), s.preco()));
    }
}
