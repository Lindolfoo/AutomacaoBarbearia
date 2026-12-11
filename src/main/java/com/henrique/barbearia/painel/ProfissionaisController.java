package com.henrique.barbearia.painel;

import com.henrique.barbearia.agenda.CatalogoService;
import com.henrique.barbearia.agenda.ExpedienteService;
import com.henrique.barbearia.core.usuario.UsuarioService;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/painel/profissionais")
@RequiredArgsConstructor
class ProfissionaisController {

    private final CatalogoService catalogo;
    private final ExpedienteService expedientes;
    private final UsuarioService usuarios;

    @GetMapping
    String listar(Model model) {
        model.addAttribute("profissionais", catalogo.profissionais());
        return "painel/profissionais";
    }

    @PostMapping
    String criar(@RequestParam String nome, RedirectAttributes avisos) {
        var novo = catalogo.criarProfissional(nome);
        avisos.addFlashAttribute("sucesso", novo.getNome() + " já pode receber agendamentos. Confira o horário de trabalho abaixo.");
        return pagina(novo.getId());
    }

    @GetMapping("/{id}")
    String abrir(@PathVariable long id, Model model) {
        model.addAttribute("p", catalogo.profissional(id));
        model.addAttribute("email", usuarios.emailDoProfissional(id).orElse(null));
        model.addAttribute("servicos", catalogo.servicosAtivos());
        model.addAttribute("faz", catalogo.servicosDoProfissional(id));
        model.addAttribute("dias", ExpedienteForm.linhas(expedientes.paraEditar(id)));
        return "painel/profissional";
    }

    @PostMapping("/{id}")
    String alterar(@PathVariable long id, @RequestParam String nome, @RequestParam(defaultValue = "false") boolean ativo,
                   RedirectAttributes avisos) {
        long horariosFuturos = catalogo.alterarProfissional(id, nome, ativo);
        avisos.addFlashAttribute("sucesso", ativo || horariosFuturos == 0 ? "Alterações salvas."
                : "Profissional desativado. Ainda há " + horariosFuturos
                        + " horário(s) marcado(s), que continuam valendo. Remarque ou cancele na agenda, se for o caso.");
        return pagina(id);
    }

    @PostMapping("/{id}/horario")
    String horario(@PathVariable long id, @RequestParam boolean proprio, @RequestParam Map<String, String> campos,
                   RedirectAttributes avisos) {
        long fora = expedientes.alterar(id, proprio, ExpedienteForm.ler(campos));
        avisos.addFlashAttribute("sucesso", fora == 0 ? "Horário salvo."
                : "Horário salvo. " + fora + " atendimento(s) já marcado(s) ficaram fora dele e continuam valendo. "
                        + "Confira na agenda.");
        return pagina(id);
    }

    @PostMapping("/{id}/servicos")
    String servicos(@PathVariable long id, @RequestParam(defaultValue = "") Set<Long> servico, RedirectAttributes avisos) {
        catalogo.definirServicosDoProfissional(id, servico);
        avisos.addFlashAttribute("sucesso", "Serviços salvos.");
        return pagina(id);
    }

    @PostMapping("/{id}/acesso")
    String criarAcesso(@PathVariable long id, @RequestParam String email, @RequestParam String senha,
                       RedirectAttributes avisos) {
        var profissional = catalogo.profissional(id);
        if (!profissional.isAtivo()) {
            throw new RegraDeNegocioException("Reative o profissional antes de criar o acesso.");
        }
        usuarios.criarAcesso(id, profissional.getNome(), email, senha);
        avisos.addFlashAttribute("sucesso", "Acesso criado. Passe o e-mail e a senha para " + profissional.getNome() + ".");
        return pagina(id);
    }

    @PostMapping("/{id}/acesso/senha")
    String redefinirSenha(@PathVariable long id, @RequestParam String senha, RedirectAttributes avisos) {
        usuarios.redefinirSenhaDoProfissional(id, senha);
        avisos.addFlashAttribute("sucesso", "Senha trocada. Os aparelhos que estavam conectados foram desconectados.");
        return pagina(id);
    }

    @PostMapping("/{id}/acesso/remover")
    String removerAcesso(@PathVariable long id, RedirectAttributes avisos) {
        usuarios.removerAcesso(id);
        avisos.addFlashAttribute("sucesso", "Acesso removido.");
        return pagina(id);
    }

    private static String pagina(long id) {
        return "redirect:/painel/profissionais/" + id;
    }
}
