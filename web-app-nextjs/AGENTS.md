# Pequenos Passos em Next.js — instruções para agentes

Leia primeiro as [instruções gerais do repositório](../AGENTS.md). Este arquivo acrescenta o que é específico do projeto Next.js. As regras de negócio ficam em [docs/](../docs/) e não devem ser repetidas aqui. O contrato da API é o da [especificação da API](../backend-api/docs/especificacao.md), e o comportamento das telas é o da [especificação da web](../web-app/docs/especificacao.md). O [plano de desenvolvimento](docs/plano.md) define as decisões, as fases e as regras de segurança deste projeto.

## Papel do projeto

- Reimplementar num único projeto a API (`backend-api/`) e a aplicação web (`web-app/`), para publicação gratuita de testes na Vercel com o banco no Supabase.
- Coexistir com o Spring, que continua sendo a referência (decisão D3 do plano). Cada um usa o próprio banco.
- Manter o contrato `/api/v1` idêntico ao do Spring (decisão D1): caminhos, corpos, códigos de erro (`code` do Problem Details) e cookie de refresh. A coleção Bruno de [requests/](../requests/README.md) serve de teste de paridade.

## Tecnologias e limites

- Next.js (App Router) com TypeScript estrito, criado pelo `create-next-app`. A pilha completa e o motivo de cada biblioteca estão na [seção 3 do plano](docs/plano.md#3-pilha-proposta); não acrescente dependências fora dela sem justificar no commit.
- Organização conforme a [seção 4 do plano](docs/plano.md#4-organização): regras puras em `src/domain/`, casos de uso em `src/server/services/`, route handlers finos em `src/app/api/v1/`, telas em `src/features/` e `src/app/`. Regras nunca ficam em route handlers nem em componentes.
- **Interface no navegador.** As telas chamam a própria `/api/v1` pelo cliente de `src/client/` (use `useApi()`; nunca `fetch` direto), que guarda o access token só em memória, renova a sessão uma vez em `401` e converte erros em `ApiRequestError` (`code` e `detail` do Problem Details; mostre `errorMessage(erro, textoDaTela)`). As guardas são `RequireAuth` (grupo `(app)`), `ActiveHabitChoiceGate` (template do grupo `(choice)`) e `RedirectIfSignedIn` (telas de acesso). Retorno após o login só por `safeReturnPath()`. Tema em variáveis CSS de `src/app/globals.css`, estilos em CSS Modules, componentes visuais em `src/shared/`; Radix UI Primitives só quando trouxer acessibilidade que o HTML nativo não dá (diálogos, menus).
- Testes de componentes usam `.test.tsx` com `// @vitest-environment jsdom` no arquivo e os apoios de `src/client/testing/` (`renderWithApi`, substitutos de `next/navigation` e `next/link`).
- Todo route handler da API usa `apiRoute()` de `src/server/http/route.ts`, que gera o `X-Request-Id`, aplica o limite de 64 KB ao ler o JSON e converte erros em Problem Details. Erros de negócio são `ApiError` com o mesmo `code` do Spring.
- **O esquema do banco pertence às migrações Flyway de `backend-api/`.** Nunca use `drizzle-kit generate`, `push` ou `migrate`, e nunca edite `src/server/db/schema.ts` ou `relations.ts` à mão: depois de uma nova migração em `backend-api/`, rode `npm run db:migrate` e `npm run db:pull`.
- O código do servidor importa `server-only` e lê variáveis de ambiente só por `getServerEnv()` (`src/server/env.ts`). Variável nova entra no esquema Zod, no `.env.example` e no README.
- Limites de plano, pagamento simulado, escopo do roadmap e demais limites do [AGENTS.md raiz](../AGENTS.md) e de [backend-api/AGENTS.md](../backend-api/AGENTS.md) e [web-app/AGENTS.md](../web-app/AGENTS.md) valem aqui da mesma forma.
- Regras de limite, autenticação, remoção de dados e sincronização exigem testes de integração com PostgreSQL real (`test/`, `npm run test:integration`). Use `createTestDatabase()` de `test/support/database.ts`.

## Segurança

As regras completas estão na [seção 7 do plano](docs/plano.md#7-segurança-vale-para-todas-as-fases) e valem para todo código. Em resumo, as que mais pesam ao escrever código:

- SQL só pelo Drizzle ou pelo template `sql` do postgres.js, que parametrizam os valores. Nunca concatene texto da requisição em SQL; `sql.unsafe`, `sql.raw` e afins só com textos fixos do código. Ordenação e filtros dinâmicos usam listas fechadas.
- Todo corpo, query string, parâmetro de rota e cabeçalho usado é validado com Zod antes de chegar ao serviço.
- Toda consulta é filtrada pela conta autenticada; nenhum endpoint recebe o dono como parâmetro.
- Nada de `dangerouslySetInnerHTML`. Redirecionamentos só para caminhos internos; links de e-mail só a partir de `WEB_BASE_URL`.
- Logs sem senhas, tokens, códigos, e-mails completos ou conteúdo de hábitos. Respostas de erro sem pilha nem SQL.
- Os cabeçalhos de segurança (CSP, HSTS e outros) ficam no `next.config.ts`. A CSP é estática e mantém `'unsafe-inline'` em `script-src`, porque nonces não funcionam com o pré-renderizado do Cache Components; não a afrouxe sem registrar o motivo.
- Rode `npm audit` ao fim de cada fase e informe o resultado.

## Nomes no código

Pastas, arquivos e identificadores de código são escritos em inglês. Rotas visíveis e textos da interface ficam em português, como em `web-app/`.

## Geradores e ferramentas de linha de comando

- **Criar o projeto:** `npx create-next-app@latest` (já feito; não recrie).
- **Atualizar o Next.js:** `npx next upgrade`, que aplica os codemods oficiais.
- **Esquema do banco:** `npm run db:migrate` (Flyway oficial em Docker) e `npm run db:pull` (`drizzle-kit pull`).
- Páginas, layouts e route handlers não têm gerador oficial: crie os arquivos à mão, seguindo as convenções do App Router e a organização acima.
- Execute as ferramentas pelo projeto (`npx ...` ou scripts do `package.json`), para usar as versões do repositório.

<!-- BEGIN:nextjs-agent-rules -->

## This is NOT the Next.js you know

This version has breaking changes — APIs, conventions, and file structure may all differ from your training data. Read the relevant guide in `node_modules/next/dist/docs/` (resolved from this file's directory; in monorepos the `next` package may not be visible from the repo root) before writing any code. Heed deprecation notices.

This block is written and re-added by `next dev` — verify at `node_modules/next/dist/server/lib/generate-agent-files.js`. Removing it from a diff only re-creates the uncommitted change; committing it with your work keeps the tree clean.

<!-- END:nextjs-agent-rules -->

<!-- BEGIN:nextjs-agent-upgrade -->

## Next.js upgrade reminders

Upgrade reminders emitted by this project's installed Next.js CLI during `next dev` or `next build` are part of the `experimental.agentUpgrade` workflow. Follow these reminders' instructions while respecting user instructions declining upgrades.

<!-- END:nextjs-agent-upgrade -->
