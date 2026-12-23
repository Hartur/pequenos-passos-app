# Pequenos Passos em Next.js

API (`/api/v1`) e aplicação web do Pequenos Passos num único projeto Next.js, para publicação gratuita de testes na Vercel com o banco no Supabase. Decisões, fases e regras de segurança estão no [plano](docs/plano.md); as instruções para agentes, no [AGENTS.md](AGENTS.md).

O projeto usa o mesmo banco PostgreSQL do Spring (`backend-api/`), com as mesmas tabelas no schema `app`. O esquema pertence às migrações Flyway de `backend-api/`; aqui elas só são aplicadas e introspectadas.

## Requisitos

- Node.js 24 e npm.
- Docker, para o PostgreSQL local, o Flyway (`db:migrate`) e os testes de integração.

## Execução local

Na raiz do repositório, suba o PostgreSQL do `compose.yaml`:

```sh
docker compose up -d database
```

Nesta pasta:

```sh
cp .env.example .env.local   # valores locais do compose.yaml; ajuste se precisar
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
| `DATABASE_URL` | conexão com o PostgreSQL (`postgres://usuario:senha@host:porta/banco`). No deploy, a string do pooler do Supabase em modo transação (porta 6543). |
| `DATABASE_POOL_MAX` | máximo de conexões por instância; padrão 5. Na Vercel, prefira 1 a 3. |
| `MIGRATION_DATABASE_URL` | só para `db:migrate`; se ausente, usa `DATABASE_URL`. No Supabase, use a conexão direta ou o pooler em modo sessão (porta 5432), porque o Flyway precisa de sessão. Aceita `?sslmode=require`. |

As demais variáveis previstas (seção 8 do plano: segredo do JWT, SMTP, `WEB_BASE_URL`, `CRON_SECRET` e outras) entram junto com as fases que as usam.

## Banco e pooler do Supabase

- O cliente usa postgres.js com `prepare: false`, porque o pooler em modo transação não aceita prepared statements; os valores continuam indo como parâmetros. Um teste de integração confirma que `SELECT ... FOR UPDATE`, `SKIP LOCKED` e `REPEATABLE READ` funcionam nesse modo (contra o PostgreSQL direto, não contra o pooler).
- O Supabase gratuito pausa o projeto depois de cerca de uma semana sem atividade; a reativação é manual, pelo painel.

## Testes de integração

`npm run test:integration` sobe um único contêiner `postgres:18`, aplica as migrações em ordem numérica num banco modelo e cria um banco novo por arquivo de teste a partir dele. Em hosts com SELinux (Fedora, RHEL), o Ryuk, contêiner do Testcontainers que remove os demais, precisa ser privilegiado para acessar o socket do Docker; por isso o padrão aqui é `TESTCONTAINERS_RYUK_PRIVILEGED=true`, como no Testcontainers para Java. Defina a variável como `false` para mudar.

## Segurança

Os cabeçalhos de segurança ficam no `next.config.ts`: CSP restritiva (estática, com `'unsafe-inline'` em `script-src`, porque nonces não funcionam com o pré-renderizado do Cache Components), `X-Content-Type-Options`, `Referrer-Policy: no-referrer`, `frame-ancestors 'none'`, `X-Frame-Options`, HSTS e `Permissions-Policy`. O cabeçalho `X-Powered-By` é desativado. As demais regras estão na [seção 7 do plano](docs/plano.md#7-segurança-vale-para-todas-as-fases).
