# Como contribuir

## Fluxo

Usamos o GitHub Flow: a `main` está sempre pronta para ir ao ar, e toda mudança entra por pull request.

1. Atualize a `main` e crie uma branch a partir dela.
2. Faça commits pequenos, cada um com uma mudança só.
3. Rode `./mvnw verify` antes de abrir o pull request.
4. Abra o pull request para a `main` e preencha o modelo.
5. Depois da aprovação e do CI verde, faça o merge com **Create a merge commit** e apague a branch.

Ninguém faz commit direto na `main`.

## Nome da branch

`<tipo>/<descricao-curta>`, em minúsculas, sem acento, com hífens:

| Tipo | Quando usar | Exemplo |
|---|---|---|
| `feat/` | função nova | `feat/lista-de-espera` |
| `fix/` | correção de defeito | `fix/lembrete-duplicado` |
| `docs/` | só documentação | `docs/guia-de-deploy` |
| `refactor/` | muda o código sem mudar o comportamento | `refactor/calculadora-de-horarios` |
| `test/` | só testes | `test/remarcacao-concorrente` |
| `chore/` | build, dependências, scripts, CI | `chore/atualiza-spring-boot` |
| `hotfix/` | correção urgente do que está no ar | `hotfix/webhook-recusado` |

## Mensagem de commit

Seguimos o [Conventional Commits](https://www.conventionalcommits.org/pt-br/), com a descrição em português:

```
<tipo>(<escopo>): <o que muda, no presente, em minúsculas e sem ponto final>

<por que mudou e o que muda para quem usa, em linhas de até 72 caracteres>
```

- **Tipos:** `feat`, `fix`, `docs`, `refactor`, `test`, `perf`, `build`, `ci`, `chore`.
- **Escopo:** o módulo afetado: `core`, `agenda`, `mensageria`, `agendador`, `painel`, `api`, `cadastro`, `banco`,
  `seguranca`, `ops`.
- **Título:** até 72 caracteres e completa a frase "este commit...". Exemplo: `feat(agenda): adiciona lista de espera`.
- **Corpo:** explica o porquê. O diff já mostra o como.
- **Mudança que quebra algo** (variável nova obrigatória, endpoint removido): `!` depois do tipo e um rodapé
  `BREAKING CHANGE: <o que fazer>`.

Exemplo:

```
fix(mensageria): repete a resposta do robô em conflito com o painel

Se o dono mudava um horário pelo painel no mesmo instante em que o
cliente tocava num botão, o cliente ficava sem resposta. Como nada foi
gravado nem enviado, o robô repete uma vez.
```

## Pull request

- Um assunto por pull request. Se a descrição precisar de "e também", provavelmente são dois.
- Função nova vem com teste. A cobertura mínima de 70% em `agenda` e `mensageria` é conferida pelo CI.
- Migração já aplicada não se edita: crie `V<n>__descricao.sql`.
- Mudou um modelo de mensagem da Meta? Atualize `docs/whatsapp.md`.
- Variável de ambiente nova? Atualize `.env.example` e `docs/deploy.md`.

As regras do código (tenant, agenda, WhatsApp, segurança e painel) estão no [CLAUDE.md](CLAUDE.md).

## Versões

Seguimos o [Versionamento Semântico](https://semver.org/lang/pt-BR/) (`MAIOR.MENOR.CORREÇÃO`):

- **CORREÇÃO** (`0.1.1`): só correções.
- **MENOR** (`0.2.0`): funções novas que não quebram nada.
- **MAIOR** (`1.0.0`): algo deixa de funcionar como antes. A `1.0.0` marca o fim do piloto.

Para lançar uma versão:

1. Mova o que está em "Não lançado" no [CHANGELOG.md](CHANGELOG.md) para a versão nova, com a data.
2. Mude `<version>` no `pom.xml`.
3. Faça o merge na `main` e marque o commit com uma etiqueta anotada:

```bash
git tag -a v0.2.0 -m "Versão 0.2.0"
git push origin v0.2.0
```
