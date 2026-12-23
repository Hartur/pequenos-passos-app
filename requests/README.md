# Requests da API

Coleção Bruno para a API local. Abra a pasta `requests` no Bruno e selecione o ambiente **Local** (Spring, `http://localhost:8080`) ou **Next.js** (`web-app-nextjs/`, `http://localhost:3000`). Os dois servidores seguem o mesmo contrato; as diferenças conhecidas estão no [README do Next.js](../web-app-nextjs/README.md#diferenças-em-relação-ao-spring).

1. Inicie a API e o PostgreSQL conforme `backend-api/README.md`.
2. Execute **Cadastrar conta** com e-mail próprio para desenvolvimento e senha com pelo menos 12 caracteres. A API envia por e-mail um código de 5 dígitos e um link de confirmação; abra o link ou informe o e-mail e o código em **Confirmar e-mail** antes de entrar. Se o código expirar ou for invalidado após 5 tentativas erradas, use **Reenviar confirmação de e-mail** para receber um novo. O cadastro não cria uma sessão automaticamente.
3. Depois de confirmar o e-mail, execute **Entrar**. A resposta Android inclui `accessToken` e `refreshToken`; copie-os para as variáveis do ambiente Local.
4. Use **Criar hábito**, copie o `id` da resposta para `habitId`; para registros, copie um UUID escolhido para `logId`.
5. Para exportação, copie o `requestId` para `dataRequestId` e consulte o status antes de baixar.
6. Para sincronização, **Receber alterações** lê as mudanças da conta (copie `nextCursor` para o parâmetro `cursor` na leitura seguinte) e **Enviar alterações** envia um lote de hábito e registro com os mesmos `habitId` e `logId` das requests anteriores.

As requests autenticadas usam `Bearer {{accessToken}}`. Para refresh/logout em modo Android, o token vai no corpo. Requests de exclusão, cancelamento e alteração de senha têm efeitos reais na conta local.

Os arquivos `payloads/*.json` documentam os corpos de exemplo. Os corpos também estão embutidos nos `.bru`, pois esse é o formato executável de request do Bruno.

## Pela linha de comando

A [CLI do Bruno](https://docs.usebruno.com/bru-cli/overview) roda uma request por vez, nesta pasta, e aceita as variáveis na linha de comando, sem alterar os ambientes versionados:

```sh
npx @usebruno/cli run "auth/Entrar.bru" --env Next.js --env-var baseUrl=http://localhost:3000 -o resultado.json
```

As requests não têm asserções e dependem de valores das anteriores (tokens, `habitId`, `dataRequestId`) e do código do e-mail, então rode-as uma a uma, na ordem do passo a passo acima, passando cada valor com `--env-var`. Rodar a pasta inteira com `-r` não reproduz o fluxo: as pastas não seguem a ordem do passo a passo, e sem as variáveis as requests autenticadas respondem `401`. A CLI marca como aprovada toda request que recebe resposta, mesmo `4xx`: confira o status e o corpo no arquivo de resultado.
