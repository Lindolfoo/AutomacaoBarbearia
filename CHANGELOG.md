# Mudanças

Tudo o que muda para quem usa o sistema, versão a versão. O formato segue o
[Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/), e as versões seguem o
[Versionamento Semântico](https://semver.org/lang/pt-BR/).

## [Não lançado]

### Ambiente local

- O painel abre com clientes e horários fictícios, recriados a cada subida com datas do dia, para demonstrar o
  sistema sem cadastrar nada. Desligue com `DEMONSTRACAO=false`.

## [0.1.0] - 2026-12-14

Primeira versão, para o piloto na Corte Black Barbearia.

### Cliente, pelo WhatsApp

- Marca horário escolhendo serviço, profissional (ou qualquer um), dia e hora.
- Remarca e cancela pelo próprio WhatsApp e pode pedir para falar com uma pessoa.
- Recebe lembrete 24 h antes, com botões para confirmar, remarcar ou cancelar.
- É avisado quando a barbearia remarca ou cancela o horário.
- Recebe convite para voltar depois de um tempo sem aparecer, só se tiver aceitado, e sempre com a opção PARAR.
- Página pública de privacidade e pedido para apagar os dados.

### Dono, pelo painel

- Telas Hoje, Agenda, Clientes, Resumo e Conversas, feitas para o celular, com tema escuro e claro.
- Encaixe, bloqueio de horário e remarcação pelo painel.
- Horário de trabalho e serviços próprios de cada profissional.
- Sino com o que os clientes marcaram, remarcaram ou cancelaram, e aviso opcional pelo WhatsApp.
- Recuperação de senha por e-mail.

### Barbeiro

- Login próprio, criado pelo dono.
- Vê a agenda de todos, mas só altera a própria. Não vê faturamento, clientes nem cadastros.

### Por baixo

- Várias barbearias no mesmo servidor, cada uma vendo só os próprios dados.
- Dois clientes nunca ficam com o mesmo horário do mesmo profissional.
- API REST com login, documentada em `/swagger-ui.html`.
- Docker com HTTPS automático, backup diário, restauração ensaiada e CI no GitHub Actions.

[Não lançado]: https://github.com/Lindolfoo/AutomacaoBarbearia/compare/v0.1.0...HEAD
[0.1.0]: https://github.com/Lindolfoo/AutomacaoBarbearia/releases/tag/v0.1.0
