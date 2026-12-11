# Configurar o WhatsApp

## 1. Número

Um número que já está no aplicativo WhatsApp ou WhatsApp Business tem dois caminhos para ir à Cloud API:

- **Só Cloud API**: o número sai do aplicativo. A barbearia passa a responder pelo painel, em *Conversas*.
- **Coexistência**: o mesmo número continua no WhatsApp Business. Depende de a Meta liberar para a conta, e a
  conexão é feita pelo *Embedded Signup*. O sistema **não** lê o que for enviado pelo aplicativo: se você
  responder por lá, o robô não sabe e pode responder junto.

Antes de mexer no número real da barbearia, faça tudo com o **número de teste** que a Meta oferece.

## 2. Aplicativo na Meta

1. Em [developers.facebook.com](https://developers.facebook.com), crie um app do tipo Empresa e adicione **WhatsApp**.
2. Em *WhatsApp > Configuração da API*, copie a **Identificação do número de telefone** para
   `CADASTRO_PHONE_NUMBER_ID`.
3. Em *Configurações do app > Básico*, copie a **Chave secreta** para `META_APP_SECRET`.
4. Em *Configurações do negócio > Usuários do sistema*, crie um usuário, dê acesso ao app e à conta do WhatsApp
   e gere um token permanente com `whatsapp_business_messaging` e `whatsapp_business_management`. É o `META_TOKEN`.
5. Ainda em *Básico*, informe `https://SEU-DOMINIO/privacidade` como URL da **Política de Privacidade** e
   `https://SEU-DOMINIO/privacidade#apagar` em **Exclusão de dados do usuário**.
6. Com a aplicação no ar, em *WhatsApp > Configuração > Webhook*:
   - URL: `https://SEU-DOMINIO/webhook/whatsapp`
   - Token de verificação: o mesmo valor de `META_TOKEN_VERIFICACAO`
   - Assine o campo **messages**.

## 3. Modelos de mensagem

Crie em *Gerenciador do WhatsApp > Modelos de mensagem*, idioma **Português (BR)**. O nome, a ordem das
variáveis e a ordem dos botões precisam ser exatamente estes, porque o código depende deles.
A data e hora chegam assim: `sexta, 11/12, às 15:45`.

### `lembrete_agendamento` (Utilidade)

> Oi, {{1}}! Lembrete do seu horário na {{2}}: {{3}}. {{4}} com {{5}}. Você confirma?

Variáveis: cliente, barbearia, data e hora, serviço, profissional. Vai também para o cliente que o dono encaixou
pelo painel com telefone; se ele nunca escreveu, este é o primeiro contato.
Botões de resposta rápida: `Confirmo`, `Remarcar`, `Cancelar`.

### `agendamento_cancelado` (Utilidade)

> Oi, {{1}}. Seu horário na {{2}} de {{3}} foi cancelado pela barbearia. Desculpe o transtorno! Quer marcar outro horário?

Variáveis: cliente, barbearia, data e hora.
Botão de resposta rápida: `Agendar horário`.

Usado quando o dono cancela pelo painel e o cliente não escreve há mais de 24 h.

### `agendamento_alterado` (Utilidade)

> Oi, {{1}}! Seu horário na {{2}} mudou para {{3}}, com {{4}}. Se não puder nesse horário, é só remarcar ou cancelar por aqui.

Variáveis: cliente, barbearia, data e hora, profissional.
Botão de resposta rápida: `Meus horários`.

Usado quando o dono remarca pelo painel e o cliente não escreve há mais de 24 h.

### `cliente_aguardando` (Utilidade)

> Cliente esperando: {{1}} pediu para falar com um atendente da {{2}}. Responda pelo painel, em Conversas.

Variáveis: cliente, barbearia. Sem botões. Enviado ao WhatsApp do dono, se ele preencher o número em *Ajustes*.

### `aviso_agenda` (Utilidade)

> Agenda da {{1}}: {{2}} {{3}} o horário de {{4}}. Serviço: {{5}}, com {{6}}.

Variáveis: barbearia, cliente, `marcou`, `mudou para` ou `cancelou`, data e hora, serviço, profissional. Sem botões.
Só é usado se o dono ligar os avisos da agenda no WhatsApp em *Ajustes*; sem isso, pode deixar de criar.

### `convite_retorno` (Marketing)

> Oi, {{1}}! Faz um tempo desde o seu último corte na {{2}}. Quer marcar um horário? Para não receber mais convites, toque em PARAR.

Variáveis: cliente, barbearia.
Botões de resposta rápida: `Agendar horário`, `PARAR`.

## 4. Testar com a Meta na sua máquina

A Meta precisa alcançar o webhook por HTTPS. Use um túnel (ngrok ou cloudflared) para a porta 8080 e rode:

```bash
export WHATSAPP_PROVEDOR=cloud META_TOKEN=... META_APP_SECRET=... META_TOKEN_VERIFICACAO=...
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

A barbearia local usa um `phone_number_id` fictício. Troque pelo do número de teste:

```bash
docker compose exec postgres psql -U barbearia -c \
  "UPDATE barbearia SET whatsapp_phone_number_id = 'ID_DO_NUMERO_DE_TESTE' WHERE id = 1"
```

## Se algo não funcionar

| Sintoma | Onde olhar |
|---|---|
| `assinatura inválida` no log | `META_APP_SECRET` é de outro app |
| `phone_number_id sem barbearia ativa` | O ID cadastrado é diferente do número que recebeu a mensagem |
| `código 132001` | Modelo ainda não aprovado, ou nome ou idioma diferente |
| `código 131047` | Texto livre fora da janela de 24 h |
| `código 190` | Token expirado ou revogado |
