# Colocar no ar

Precisa de uma VPS Linux (2 vCPU e 4 GB bastam) com Docker, e um domínio com registro **A** apontando para ela.
Libere só as portas 22, 80 e 443.

## Primeira vez

```bash
sudo mkdir -p /opt/barbearia/scripts && sudo chown -R "$USER" /opt/barbearia
git clone https://github.com/Lindolfoo/AutomacaoBarbearia.git /opt/barbearia
cd /opt/barbearia
cp .env.example .env && chmod 600 .env
nano .env                                                  # preencha tudo
docker compose -f docker-compose.prod.yml up -d --build
docker compose -f docker-compose.prod.yml logs -f app
```

Entre em `https://SEU-DOMINIO`, **troque a senha** (na tela Hoje, ícone de ajustes > Conta) e apague `CADASTRO_SENHA` do
`.env`. Em *Ajustes*, cadastre serviços, profissionais e horário de funcionamento: o robô só agenda depois disso.

## Atualizar

Na VPS: `git pull && docker compose -f docker-compose.prod.yml up -d --build`.

Ou pelo GitHub, em *Actions > Deploy > Run workflow*, depois de cadastrar os segredos listados em
[deploy.yml](../.github/workflows/deploy.yml). Nesse caso a VPS baixa a imagem do GitHub: se o pacote for
privado, faça `docker login ghcr.io` nela uma vez.

## Se alguém esquecer a senha

Um barbeiro: o dono cria outra em *Ajustes > Profissionais*. O dono: pelo link *Esqueci minha senha*, se as variáveis
`SMTP_*` e `EMAIL_REMETENTE` estiverem preenchidas. Sem e-mail configurado, só pelo servidor:

```bash
docker compose -f docker-compose.prod.yml exec postgres psql -U barbearia \
  -c "CREATE EXTENSION IF NOT EXISTS pgcrypto" \
  -c "UPDATE usuario SET senha_hash = crypt('SENHA-PROVISORIA', gen_salt('bf', 10)), senha_alterada_em = now() WHERE email = 'EMAIL-DO-DONO'"
```

Peça para ele trocar a senha assim que entrar.

## Backup

Instale e configure o [rclone](https://rclone.org) com um destino fora da VPS, preencha `BACKUP_DESTINO` no
`.env` e agende com `crontab -e`:

```
0 3 * * * /opt/barbearia/scripts/backup.sh >> /opt/barbearia/backups/backup.log 2>&1
```

Teste a restauração antes de precisar dela: `scripts/restaurar.sh backups/ARQUIVO.dump`.

## Monitoramento

Cadastre `https://SEU-DOMINIO/actuator/health` no UptimeRobot.

## Antes de atender uma barbearia de verdade

- [ ] Contrato simples: a barbearia é **controladora** dos dados e você é **operador** (LGPD).
- [ ] `/privacidade` lida e aprovada por quem responde pelos dados, com `CONTATO_PRIVACIDADE` preenchido.
- [ ] Os modelos de mensagem aprovados pela Meta.
- [ ] Um backup restaurado com sucesso.
- [ ] Um agendamento, um cancelamento e um lembrete testados com o número real.
