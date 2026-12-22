# Automação para barbearia

O cliente marca horário pelo WhatsApp, recebe um lembrete 24 h antes e é convidado a voltar quando some.
O dono acompanha a agenda num painel feito para o celular, e cada barbeiro pode ter o próprio login, com o qual vê a agenda de todos mas só mexe na dele. Um só servidor atende várias barbearias, e cada
uma vê apenas os próprios dados.

## Rodar na sua máquina

Precisa de Java 21 e Docker.

```bash
docker compose up -d                                     # banco
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev    # aplicação
```

| Endereço | O que é |
|---|---|
| http://localhost:8080/dev/simulador | Converse com o robô como se fosse o cliente, sem conta na Meta |
| http://localhost:8080/painel | Painel do dono: `dono@corteblack.local` / `corteblack` |
| http://localhost:8080/swagger-ui.html | Documentação da API |

Os serviços, preços, profissionais e horário de funcionamento do ambiente local são **exemplos**.

O painel já abre com movimento: a cada subida, o ambiente local recria **72 clientes fictícios** (telefones
`(11) 98888-0001` a `98888-0072`) com o último mês de atendimentos, a agenda de hoje e da semana seguinte e
alguns clientes sumidos para a reativação. As datas acompanham o dia em que você roda, e o que você criar com
outros clientes fica intacto. Para começar com o painel vazio: `DEMONSTRACAO=false ./mvnw spring-boot:run ...`.

Para recomeçar do zero: `docker compose down -v`.

"Esqueci minha senha" não envia e-mail no ambiente local: o link aparece no terminal.

## Testes

```bash
./mvnw verify
```

Usa PostgreSQL de verdade (Testcontainers) e exige 70% de cobertura nos módulos `agenda` e `mensageria`.
O relatório fica em `target/site/jacoco/index.html`.

## Colocar no ar

1. Configure o número e os modelos de mensagem na Meta: [docs/whatsapp.md](docs/whatsapp.md).
2. Prepare o servidor e suba a aplicação: [docs/deploy.md](docs/deploy.md).

## Como o código está organizado

Veja o [CLAUDE.md](CLAUDE.md), que também orienta o Claude Code e os agentes em `.claude/agents`.

## Contribuir

Fluxo de branches, padrão de commits e versões: [CONTRIBUTING.md](CONTRIBUTING.md). Histórico de versões:
[CHANGELOG.md](CHANGELOG.md).
