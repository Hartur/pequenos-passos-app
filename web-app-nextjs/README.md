# Pequenos Passos em Next.js

API (`/api/v1`) e aplicação web do Pequenos Passos num único projeto Next.js, para publicação gratuita de testes na Vercel com o banco no Supabase. Decisões, fases e regras de segurança estão no [plano](docs/plano.md); as instruções para agentes, no [AGENTS.md](AGENTS.md).

O projeto usa o mesmo banco PostgreSQL do Spring (`backend-api/`), com as mesmas tabelas no schema `app`. O esquema pertence às migrações Flyway de `backend-api/`; aqui elas só são aplicadas e introspectadas.

## Requisitos

- Node.js 24 e npm.
- Docker, para o PostgreSQL local, o Flyway (`db:migrate`) e os testes de integração.

## Execução local

Na raiz do repositório, suba o PostgreSQL do `compose.yaml`:

```sh
docker compose up -d database mailhog
```

Nesta pasta:

```sh
cp .env.example .env.local   # valores locais do compose.yaml; ajuste se precisar
# preencha SECURITY_JWT_SECRET em .env.local (openssl rand -base64 32)
npm install
npm run db:migrate           # aplica as migrações Flyway de backend-api/
npm run dev                  # http://localhost:3000
```

Confira a saúde em http://localhost:3000/actuator/health, que responde `{"status":"UP"}` quando o banco está acessível e `503` com `{"status":"DOWN"}` quando não está.

O Spring e o Next.js não devem usar o mesmo banco ao mesmo tempo, porque as tarefas agendadas rodariam em dobro (decisão D3 do plano). Se o Spring também estiver rodando localmente, use um banco separado para cada um.

## Scripts

| Comando | Para |
|---|---|
| `npm run dev` | servidor de desenvolvimento em http://localhost:3000 |
| `npm run build` | build de produção (não precisa de variáveis de ambiente) |
| `npm start` | executa o build de produção |
| `npm run lint` | ESLint |
| `npm test` | testes unitários (Vitest, sem Docker) |
| `npm run test:integration` | testes de integração com PostgreSQL 18 em Testcontainers (exige Docker) |
| `npm run db:migrate` | aplica as migrações de `backend-api/` com a imagem oficial `flyway/flyway`; aceita `info` e `validate` (`npm run db:migrate -- info`) |
| `npm run db:pull` | regera `src/server/db/schema.ts` e `relations.ts` com `drizzle-kit pull` a partir do banco migrado |

Depois de uma nova migração em `backend-api/`, rode `npm run db:migrate` e `npm run db:pull` e versione o esquema regerado. Nunca use `drizzle-kit generate`, `push` ou `migrate`.

## Variáveis de ambiente

O Next.js lê `.env.local` em desenvolvimento; os scripts `db:migrate` e `db:pull` também. Nenhum valor real entra no repositório: o [.env.example](.env.example) traz só os valores locais do `compose.yaml`. As variáveis são validadas na primeira vez que o servidor precisa delas (`src/server/env.ts`), e uma variável ausente ou inválida interrompe a requisição com uma mensagem que cita o nome dela, nunca o valor.

| Variável | Uso |
|---|---|
| `DATABASE_URL` | conexão com o PostgreSQL (`postgres://usuario:senha@host:porta/banco`). No deploy, a string do pooler do Supabase em modo transação (porta 6543). Host remoto exige TLS (veja abaixo). |
| `DATABASE_POOL_MAX` | máximo de conexões por instância; padrão 5. Na Vercel, prefira 1 a 3. |
| `MIGRATION_DATABASE_URL` | só para `db:migrate`; se ausente, usa `DATABASE_URL`. No Supabase, use a conexão direta ou o pooler em modo sessão (porta 5432), porque o Flyway precisa de sessão. Mesma regra de TLS de `DATABASE_URL`. |
| `SECURITY_JWT_SECRET` | obrigatória. Segredo dos access tokens (JWT HS256), em Base64 padrão com pelo menos 32 bytes, lido como no Spring: com o mesmo valor, os dois aceitam os tokens um do outro. Gere com `openssl rand -base64 32`. |
| `SECURE_COOKIES` | atributo `Secure` do cookie `refresh_token`; padrão `true`. Navegadores aceitam cookies `Secure` em `http://localhost`, então só desative em último caso, e nunca no deploy. |
| `WEB_BASE_URL` | base dos links dos e-mails (`/confirmar-email` e `/redefinir-senha`), URL `http(s)` sem query nem fragmento; padrão `http://localhost:3000` só fora da Vercel. Com `VERCEL_ENV` definida (Vercel, `vercel dev` ou `.env.local` gerado por `vercel env pull`), é obrigatória; nos deploys `production` e `preview`, deve usar `https://` com o domínio público da aplicação. |
| `MAIL_HOST`, `MAIL_PORT` | servidor SMTP; padrão `localhost:1025` (o MailHog do `compose.yaml`, com a interface em http://localhost:8025). |
| `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_SMTP_AUTH` | credenciais SMTP, usadas só com `MAIL_SMTP_AUTH=true` (padrão `false`). |
| `MAIL_SMTP_STARTTLS` | `true` exige STARTTLS (padrão `false`, para o MailHog). No deploy, use `true` com a porta 587. Diferente do Spring, em que `starttls.enable` só tenta o STARTTLS, aqui um servidor sem STARTTLS faz o envio falhar. Com `MAIL_SMTP_AUTH=true`, é obrigatória, salvo com `MAIL_PORT=465`, que usa TLS implícito; sem nenhum dos dois, a validação do ambiente recusa a configuração, para que as credenciais nunca trafeguem em texto puro. |
| `MAIL_FROM` | remetente dos e-mails; padrão `no-reply@pequenos-passos.app`. |
| `DATA_EXPORT_RECOVERY_STALE_AFTER` | exportações de dados pendentes há mais que isso são geradas de novo pela recuperação; padrão `10m` (como `data-export.recovery.stale-after` do Spring; aceita `30s`, `10m`, `1h`, `PT10M`). |
| `DATA_EXPORT_RECOVERY_FAIL_AFTER` | exportações pendentes há mais que isso são marcadas como `FAILED`; padrão `1h`. Deve ser maior que `DATA_EXPORT_RECOVERY_STALE_AFTER`. |
| `SUBSCRIPTION_PERIOD` | duração de um período do premium; padrão `30d` (como `subscription.period` do Spring; aceita `5m`, `1h`, `PT5M`). Encurte só para testar o fim do premium. |
| `SYNC_TOMBSTONE_RETENTION` | por quanto tempo as marcações de remoção da sincronização são guardadas; padrão `P90D`. |
| `CRON_SECRET` | segredo das rotas `/api/cron/*`, que a Vercel envia em `Authorization: Bearer ...`; só letras e números, 32 ou mais (`openssl rand -hex 32`). Sem ele, as rotas recusam toda chamada com `401`. |

**TLS do banco.** Quando o host de `DATABASE_URL` ou `MIGRATION_DATABASE_URL` não é local, a conexão usa TLS sempre: sem `sslmode` na URL, o servidor, o `db:migrate` e o `db:pull` acrescentam `sslmode=require` (conexão cifrada, sem verificar o certificado, porque o Supabase usa uma CA própria); `sslmode=verify-full` ou `verify-ca` são respeitados (instale a CA, por exemplo com `NODE_EXTRA_CA_CERTS` ou `sslrootcert`); `disable`, `allow` e `prefer` são recusados, porque podem cair para texto puro. São locais `localhost`, `*.localhost`, `127.x.x.x`, `[::1]` e nomes sem ponto, como o serviço `database` do `compose.yaml` (só resolvem numa rede de contêineres); neles a URL é usada como está, o que mantém o PostgreSQL local e o Testcontainers sem TLS.

## Banco e pooler do Supabase

- O cliente usa postgres.js com `prepare: false`, porque o pooler em modo transação não aceita prepared statements; os valores continuam indo como parâmetros. Um teste de integração confirma que `SELECT ... FOR UPDATE`, `SKIP LOCKED` e `REPEATABLE READ` funcionam nesse modo (contra o PostgreSQL direto, não contra o pooler).
- O Supabase gratuito pausa o projeto depois de cerca de uma semana sem atividade; a reativação é manual, pelo painel.

## Testes de integração

`npm run test:integration` sobe um único contêiner `postgres:18`, aplica as migrações em ordem numérica num banco modelo e cria um banco novo por arquivo de teste a partir dele. Em hosts com SELinux (Fedora, RHEL), o Ryuk, contêiner do Testcontainers que remove os demais, precisa ser privilegiado para acessar o socket do Docker; por isso o padrão aqui é `TESTCONTAINERS_RYUK_PRIVILEGED=true`, como no Testcontainers para Java. Defina a variável como `false` para mudar. Para testar outra versão do PostgreSQL, defina `TEST_POSTGRES_IMAGE` (por exemplo, `TEST_POSTGRES_IMAGE=postgres:17 npm run test:integration`, a versão usada pelo Supabase); as migrações e os 117 testes de integração passaram no 17 em 23/12/2026.

## Autenticação

A API usa as tabelas do Spring (`app.user_account`, `app.refresh_token` e as de códigos) com os mesmos formatos: senhas BCrypt com custo 12 (contas criadas pelo Spring continuam entrando), refresh token guardado só como SHA-256 e códigos de 5 dígitos guardados só como SHA-256 de `<id do token>:<código>`. Os e-mails saem depois do commit, com `after()` do Next.js, sem atrasar a resposta; uma falha de envio só gera um aviso no log, sem endereço nem código.

Para proteger um route handler, use `authenticatedRoute()` de `src/server/auth/require-account.ts`, que entrega `accountId` ao handler e responde `401` sem corpo, como o Spring, quando não há access token válido. Filtre toda consulta por esse `accountId`.

## Hábitos, registros e limites

Os endpoints de hábitos, registros, `/me/plan` e `/reports/daily` seguem o contrato do Spring. Ao escrever um novo caso de uso que grave hábitos ou registros, reaproveite os apoios de `src/server/services/`:

- `lockAccountForWrite()` (`account-guard.ts`) trava a linha da conta (`SELECT ... FOR UPDATE`) antes de qualquer contagem, para que requisições simultâneas não passem dos limites, e devolve o relógio do banco (`clock_timestamp()`, com microssegundos) usado em todas as datas gravadas na transação. `requireActiveHabitChoiceResolved()` responde `ACTIVE_HABIT_CHOICE_REQUIRED`.
- `requireActiveHabitCapacity()` e `requireDailyLogCapacity()` (`plan-limits.ts`) convertem a política de limites em `409` com `limit`.
- `nextChangeSeq()`, `reserveChangeSeqs()`, `resendLogsOfHabit()`, `recordTombstone()` e `clearTombstone()` (`sync-sequence.ts`) mantêm `change_seq`, `version` e as marcações de remoção que a sincronização do Android vai ler. Toda alteração aceita sobe a versão e recebe um número.

Os campos tipados do corpo (UUID, datas, horários, instantes, decimais, inteiros, enums) usam os esquemas de `src/server/http/json-values.ts`, que respondem `HTTP_400` para valores que o Jackson não converteria e deixam as regras para `VALIDATION_FAILED`. Parâmetros de rota e de consulta usam `src/server/http/request-params.ts`.

## Exportação de dados (LGPD)

`/me/data-requests` segue o contrato e o formato do Spring (seção 9 da especificação da API): o ZIP traz `conta.csv`, `assinaturas.csv`, `habitos.csv`, `metas.csv` e `registros.csv`, com as mesmas colunas e formatos, e é guardado em `BYTEA` na própria solicitação. O formato fica em `src/server/services/data-export-format.ts` e a montagem em `data-export-zip.ts`.

Sem threads em segundo plano, a solicitação responde `202` e gera o arquivo em `after()`, reservando a linha com `FOR UPDATE SKIP LOCKED`; uma falha marca a solicitação como `FAILED`, e o log traz só o id da solicitação e o tipo do erro. Uma geração perdida é retomada de duas formas: a consulta de andamento de uma solicitação pendente há mais de `DATA_EXPORT_RECOVERY_STALE_AFTER` agenda a recuperação dela depois da resposta, e a rota de manutenção chama as tarefas exportadas por `src/server/services/data-export-service.ts`:

- `recoverStaleExports(now)`: gera de novo até 20 pendentes antigas e marca como `FAILED` as pendentes há mais de `DATA_EXPORT_RECOVERY_FAIL_AFTER`;
- `cleanupExpiredExports(now)`: remove as solicitações expiradas (7 dias) e os arquivos.

A geração cabe com folga na duração máxima de função da Vercel (300 s no Hobby) para o volume de testes.

## Assinatura, escolha do hábito e tarefas agendadas

`/me/subscription` (assinar, `/cancel`, `/resume`) e `/me/active-habit` seguem o contrato do Spring (seções 7 e 8 da especificação da API). O pagamento passa pela interface `PaymentGateway` (`src/server/payment/`), cuja única implementação, `SimulatedPaymentGateway`, aprova tudo com o provedor `simulated` sem contatar nenhum serviço. As transições de hábitos no fim e na volta do premium ficam em `src/server/services/plan-downgrade.ts`; ao contrário dos endpoints de hábitos, essas consultas incluem os hábitos ocultados.

A Vercel não roda tarefas em segundo plano: as tarefas agendadas do Spring viraram duas rotas chamadas pelo cron da Vercel com `GET`, ambas protegidas por `CRON_SECRET` (comparação em tempo constante) e idempotentes, porque a Vercel pode pular ou repetir uma chamada:

| Rota | Tarefas (em `src/server/cron/cron-tasks.ts`) |
|---|---|
| `/api/cron/subscriptions` | renova as assinaturas vencidas não canceladas e expira as canceladas, mudando a conta para o gratuito |
| `/api/cron/maintenance` | remove os hábitos ocultados com a data de remoção vencida, apaga as marcações de sincronização antigas, recupera e limpa as exportações de dados |

Cada item (assinatura ou conta) roda na própria transação; uma falha vai para o log só com o id técnico e não impede os demais. Cada tarefa da manutenção também roda mesmo que a anterior falhe, e a resposta traz só os nomes e as contagens (`500` se alguma falhou). Nova tarefa de manutenção entra na lista `MAINTENANCE_TASKS`.

**Frequência:** fica só no [vercel.json](vercel.json) (`crons[].schedule`, em UTC), que a Vercel lê no deploy; não há variável de ambiente para isso. Hoje as duas rotas rodam uma vez por dia (6h e 7h UTC). No plano Hobby, o mínimo é uma execução por dia, com o minuto aproximado; intervalos maiores (`0 6 */2 * *`, semanal) também são aceitos. Assim, uma assinatura vencida pode demorar até o próximo ciclo para mudar de plano. O `vercel.json` também fixa as funções em `gru1` (São Paulo), perto do banco. Para rodar uma tarefa localmente:

```sh
curl -H "Authorization: Bearer $CRON_SECRET" http://localhost:3000/api/cron/maintenance
```

## Diferenças em relação ao Spring

A coleção Bruno de [requests/](../requests/README.md) roda contra os dois servidores com o mesmo resultado (status, `code` e corpo, ignorando ids e horários), exceto nos pontos abaixo, que são deliberados ou ainda não portados:

- **Sincronização:** `GET` e `POST /api/v1/sync/changes` ainda não existem (fase F6, decisão D2 do plano) e respondem `404` `HTTP_404`.
- **Saúde:** `/actuator/health` responde só `{"status":"UP"}`, sem a lista `groups` (`liveness`, `readiness`) do Spring, e não há `/actuator/health/liveness` nem `/readiness`. Outros métodos nessa rota recebem o `405` sem corpo do próprio Next.js, e outros caminhos em `/actuator/` recebem a página 404; no Spring, ambos respondem `401`, porque exigem autenticação.
- **`OPTIONS`:** o Next.js responde `204` com `Allow` listando todos os métodos, inclusive para rotas protegidas; o Spring responde `200` com os métodos reais nas rotas públicas e `401` nas protegidas. Como web e API ficam na mesma origem, não há CORS: o Next.js não lê `CORS_ALLOWED_ORIGINS`.
- **Horários:** o Spring devolve, na resposta de `POST /me/subscription`, os instantes com nanossegundos (`.876030390Z`) e, nas consultas seguintes, com microssegundos, a precisão do banco. O Next.js usa microssegundos sempre.
- **Documentação OpenAPI:** `/api/v1/docs` e `/api/v1/api-docs` (springdoc) não foram portados; a referência continua sendo a do Spring.

## Segurança

Os cabeçalhos de segurança ficam no `next.config.ts`: CSP restritiva (estática, com `'unsafe-inline'` em `script-src`, porque nonces não funcionam com o pré-renderizado do Cache Components), `X-Content-Type-Options`, `Referrer-Policy: no-referrer`, `frame-ancestors 'none'`, `X-Frame-Options`, HSTS e `Permissions-Policy`. O cabeçalho `X-Powered-By` é desativado. As demais regras estão na [seção 7 do plano](docs/plano.md#7-segurança-vale-para-todas-as-fases).
