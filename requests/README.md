# Requests da API

Coleção Bruno para a API local (`http://localhost:8080`). Abra a pasta `requests` no Bruno e selecione o ambiente **Local**.

1. Inicie a API e o PostgreSQL conforme `backend-api/README.md`.
2. Execute **Cadastrar conta** com e-mail próprio para desenvolvimento e senha com pelo menos 12 caracteres. A resposta Android inclui `accessToken` e `refreshToken`; copie-os para as variáveis do ambiente Local.
3. Use **Criar hábito**, copie o `id` da resposta para `habitId`; para registros, copie um UUID escolhido para `logId`.
4. Para exportação, copie o `requestId` para `dataRequestId` e consulte o status antes de baixar.

As requests autenticadas usam `Bearer {{accessToken}}`. Para refresh/logout em modo Android, o token vai no corpo. Requests de exclusão, cancelamento e alteração de senha têm efeitos reais na conta local.

Os arquivos `payloads/*.json` documentam os corpos de exemplo. Os corpos também estão embutidos nos `.bru`, pois esse é o formato executável de request do Bruno.
