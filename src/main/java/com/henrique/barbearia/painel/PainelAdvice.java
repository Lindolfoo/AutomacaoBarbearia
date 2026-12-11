package com.henrique.barbearia.painel;

import com.henrique.barbearia.agenda.AvisosService;
import com.henrique.barbearia.core.barbearia.Barbearia;
import com.henrique.barbearia.core.barbearia.BarbeariaService;
import com.henrique.barbearia.core.seguranca.UsuarioLogado;
import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.mensageria.conversa.ConversaService;
import com.henrique.barbearia.mensageria.envio.EnvioFalhouException;
import com.henrique.barbearia.shared.NaoEncontradoException;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.support.RequestContextUtils;

/** Dados comuns a todas as telas e tradução de erros em aviso na própria tela. */
@ControllerAdvice(basePackageClasses = PainelAdvice.class)
@RequiredArgsConstructor
class PainelAdvice {

    private final BarbeariaService barbearias;
    private final ConversaService conversas;
    private final AvisosService avisos;

    @ModelAttribute("tema")
    String tema(@CookieValue(name = TemaController.COOKIE, required = false) String tema) {
        return TemaController.valido(tema);
    }

    @ModelAttribute("usuario")
    UsuarioLogado usuario(@AuthenticationPrincipal Jwt token) {
        return token == null ? null : UsuarioLogado.de(token);
    }

    @ModelAttribute("barbearia")
    Barbearia barbearia() {
        return TenantContext.atualOuNulo() == null ? null : barbearias.atual();
    }

    @ModelAttribute("aguardando")
    Long aguardando() {
        return TenantContext.atualOuNulo() == null ? null : conversas.aguardandoAtendente();
    }

    @ModelAttribute("novidades")
    Long novidades(@AuthenticationPrincipal Jwt token) {
        if (token == null) {
            return null;
        }
        var usuario = UsuarioLogado.de(token);
        return avisos.naoVistos(usuario.id(), usuario.profissionalId());
    }

    @ExceptionHandler({RegraDeNegocioException.class, NaoEncontradoException.class})
    ModelAndView regra(RuntimeException e, HttpServletRequest requisicao, HttpServletResponse resposta) {
        return avisar(e.getMessage(), requisicao, resposta);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ModelAndView alteradoAoMesmoTempo(HttpServletRequest requisicao, HttpServletResponse resposta) {
        return avisar("Este horário acabou de ser alterado. Atualize a página e tente de novo.", requisicao, resposta);
    }

    @ExceptionHandler(EnvioFalhouException.class)
    ModelAndView envio(HttpServletRequest requisicao, HttpServletResponse resposta) {
        return avisar("O WhatsApp não aceitou a mensagem. Tente de novo em instantes.", requisicao, resposta);
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    ModelAndView campoInvalido(HttpServletRequest requisicao, HttpServletResponse resposta) {
        return avisar("Confira os campos preenchidos e tente de novo.", requisicao, resposta);
    }

    private static ModelAndView avisar(String mensagem, HttpServletRequest requisicao, HttpServletResponse resposta) {
        if (requisicao.getHeader("HX-Request") != null) {
            resposta.setHeader("HX-Retarget", "#aviso");
            resposta.setHeader("HX-Reswap", "innerHTML show:window:top");
            return new ModelAndView("fragmentos/aviso :: erro").addObject("mensagem", mensagem);
        }
        // Abrir um link com parâmetro inválido não pode voltar para ele mesmo.
        String destino = "GET".equals(requisicao.getMethod()) ? "/painel" : Origem.de(requisicao);
        RequestContextUtils.getOutputFlashMap(requisicao).put("erro", mensagem);
        return new ModelAndView("redirect:" + destino);
    }
}
