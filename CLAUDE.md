# Automação para barbearia

Backend multi-tenant que agenda horários pelo WhatsApp, lembra o cliente 24 h antes e chama de volta
quem sumiu. Um servidor atende várias barbearias; o piloto é a Corte Black Barbearia.

## Stack

Java 21, Spring Boot 4.1 (Web MVC, Data JPA, Security, Validation), PostgreSQL 16 + Flyway,
Thymeleaf + HTMX 2, JWT (Nimbus), JUnit 5 + Mockito + Testcontainers 2 + WireMock, Maven, Docker.

> O documento original pedia Spring Boot 3, mas o suporte gratuito da linha 3.5 acabou em 30/06/2026.
> Em Spring Boot 4: Jackson é `tools.jackson.*` (não `com.fasterxml`, exceto anotações) e os testes MVC
> ficam em `org.springframework.boot.webmvc.test.autoconfigure`.

## Comandos

```bash
docker compose up -d                                        # PostgreSQL local
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev       # painel em :8080, bot em /dev/simulador
./mvnw verify                                               # testes + cobertura mínima (precisa de Docker)
./mvnw test -Dtest=CalculadoraDisponibilidadeTest           # um teste só
```

## Pacotes (`com.henrique.barbearia`)

| Pacote | Responsabilidade |
|---|---|
| `core` | barbearia, usuário, cliente, segurança (JWT), e-mail, isolamento por tenant |
| `agenda` | serviços, profissionais (horário, serviços que fazem), agendamentos, bloqueios, horários livres, avisos, relatório, dados de demonstração (só `dev`) |
| `mensageria` | webhook, envio pela Graph API, conversa e máquina de estados |
| `agendador` | jobs de lembrete, reativação e retomada de conversas pausadas |
| `painel` | telas do dono (Thymeleaf + HTMX): Hoje, Agenda, Clientes, Resumo; conversas e ajustes |
| `api` | API REST JSON (login e consulta da agenda) |
| `cadastro` | cria a barbearia e o dono a partir das variáveis `CADASTRO_*` |
| `shared` | exceções, formatação, configuração |

`agenda` e `core` não conhecem `mensageria`: avisam por eventos (`AgendamentoCriado`,
`AgendamentoCancelado`, `ClienteAnonimizado`).

Limitação conhecida: duas mensagens quase simultâneas do mesmo cliente são tratadas uma por vez, mas não
necessariamente na ordem de chegada.

## Regras que não podem ser quebradas

**Tenant**
- `barbearia_id` vem do token do usuário (painel/API) ou do `phone_number_id` da Meta (webhook).
  **Nunca** de parâmetro, formulário ou corpo da requisição.
- Toda entidade de negócio estende `EntidadeDoTenant`, que aplica o `@Filter` do Hibernate e preenche
  `barbearia_id` na gravação. Sem tenant no `TenantContext`, as consultas não devolvem nada.
- **SQL nativo e JDBC não passam pelo `@Filter`**: inclua `barbearia_id` no `WHERE`.
- Fora de uma requisição autenticada (job, `@Async`), use `TenantContext.executarComo(id, ...)`
  **antes** de abrir a transação.

**Agenda**
- Dois agendamentos nunca ocupam o mesmo horário do mesmo profissional: `AgendaService` trava o
  profissional (`FOR UPDATE`) e confere de novo; a constraint `agendamento_sem_sobreposicao` é a garantia final.
- O horário de cada profissional vem de `ExpedienteService.semanas`, sempre limitado ao da barbearia. Quem faz cada serviço
  vem de `ServicoRecusado`, que guarda só as exceções.
- Cálculo de horários fica em `CalculadoraDisponibilidade`, classe pura, sem banco nem Spring.
- Dinheiro é `BigDecimal`. Instantes são `Instant`/`TIMESTAMPTZ`; converta para o fuso da barbearia só na borda.
- Não configure `hibernate.jdbc.time_zone`: ele desloca as colunas `TIME` (expediente) conforme o fuso da JVM.
- A hora atual vem do `Clock` injetado, nunca de `Instant.now()`.

**WhatsApp**
- Webhook: validar `X-Hub-Signature-256` sobre o corpo bruto, responder 200 rápido, processar depois.
- Texto livre só até 24 h após a última mensagem do cliente; fora disso, template aprovado.
- Envio acontece **depois** do commit, nunca dentro da transação do agendamento.
- Limites: 3 botões (20 caracteres), 10 linhas por lista (título 24, descrição 72).
- Texto de modelo da Meta não começa nem termina com variável. Ao mudar um modelo no código, mude `docs/whatsapp.md`.
- Reativação só com `consentimento_mensagens = true`, e sempre com a opção PARAR.

**Segurança**
- Segredos só em variáveis de ambiente. Não registre em log telefone, conteúdo de mensagem ou token.
- Endereços em links de e-mail vêm de `app.url-publica`, nunca da requisição.
- O barbeiro (`Papel.PROFISSIONAL`) não vê faturamento, clientes nem cadastros, e só altera a própria agenda
  (`UsuarioLogado.exigirAgenda`, conferido no controlador; a dos colegas ele só vê). Bloqueio
  `geral` (feito para todos) só o dono remove. Desativar o profissional apaga o login dele.
- Formulários do painel usam `th:action` (inclui o token CSRF). Nada de JavaScript inline (CSP).

**Painel**
- Mobile-first (390 px). Cores só pelas variáveis de `painel.css`, definidas para `data-tema="escuro"` (padrão) e
  `"claro"`; toda tela precisa funcionar nos dois, com contraste de 4.5:1 e alvo de toque de 44 px.
- Ícones vêm de `static/img/icones.svg` (fragmento `icone`), nunca emoji. Fontes ficam em `static/fonts`: a CSP
  bloqueia qualquer recurso externo.
- No Thymeleaf, `th:if` é ignorado no mesmo elemento de um `th:replace`: envolva com `th:block`.
- Encaixe (`AgendaService.encaixar`) e remarcação pelo painel (`remarcarPelaBarbearia`) são do dono: podem sair do expediente e da grade de horários, mas nunca sobrepor.

## Convenções

- Código, tabelas e mensagens em português; nomes sem acento.
- Entidades sem setters públicos genéricos: métodos com nome de negócio (`concluir()`, `remarcar()`).
- Injeção por construtor. Telas recebem `record`s, não entidades (`open-in-view` está desligado).
- Erro que o usuário pode resolver = `RegraDeNegocioException`, com mensagem pronta para exibir.
- Migração já aplicada não se edita: crie `V<n>__descricao.sql`.
- Funcionalidade nova vem com teste. Cobertura mínima de 70% em `agenda` e `mensageria`.

## Versionamento

Branch por mudança (`feat/`, `fix/`, `docs/`, `chore/`...), commits no padrão Conventional Commits em português
(`feat(agenda): adiciona lista de espera`) e merge na `main` por pull request. Detalhes no
[CONTRIBUTING.md](CONTRIBUTING.md); o que muda para quem usa vai no [CHANGELOG.md](CHANGELOG.md).

## Agentes (`.claude/agents`)

- `especialista-spring`: dúvidas de arquitetura e boas práticas **antes** de implementar.
- `escritor-de-testes`: escreve e executa os testes da funcionalidade.
- `revisor-de-codigo`: revisa o diff **antes** do commit.
