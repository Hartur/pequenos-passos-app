# Requests da API

Coleção Bruno para a API local (`http://localhost:8080`). Abra a pasta `requests` no Bruno e selecione o ambiente **Local**.

1. Inicie a API e o PostgreSQL conforme `backend-api/README.md`.
2. Execute **Cadastrar conta** com e-mail próprio para desenvolvimento e senha com pelo menos 12 caracteres. A API envia por e-mail um código de 5 dígitos e um link de confirmação; abra o link ou informe o e-mail e o código em **Confirmar e-mail** antes de entrar. Se o código expirar ou for invalidado após 5 tentativas erradas, use **Reenviar confirmação de e-mail** para receber um novo. O cadastro não cria uma sessão automaticamente.
3. Depois de confirmar o e-mail, execute **Entrar**. A resposta Android inclui `accessToken` e `refreshToken`; copie-os para as variáveis do ambiente Local.
4. Use **Criar hábito**, copie o `id` da resposta para `habitId`; para registros, copie um UUID escolhido para `logId`.
5. Para exportação, copie o `requestId` para `dataRequestId` e consulte o status antes de baixar.
6. Para sincronização, **Receber alterações** lê as mudanças da conta (copie `nextCursor` para o parâmetro `cursor` na leitura seguinte) e **Enviar alterações** envia um lote de hábito e registro com os mesmos `habitId` e `logId` das requests anteriores.

As requests autenticadas usam `Bearer {{accessToken}}`. Para refresh/logout em modo Android, o token vai no corpo. Requests de exclusão, cancelamento e alteração de senha têm efeitos reais na conta local.

Os arquivos `payloads/*.json` documentam os corpos de exemplo. Os corpos também estão embutidos nos `.bru`, pois esse é o formato executável de request do Bruno.
