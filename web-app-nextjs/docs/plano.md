# Pequenos Passos em Next.js — plano de desenvolvimento

**Situação:** em execução desde 22/12/2026; andamento no quadro da seção 6.

## 1. Objetivo

Reimplementar a API backend (`backend-api/`, Spring Boot) e a aplicação web (`web-app/`, Angular) num único projeto Next.js em `web-app-nextjs/`. O projeto usa o mesmo banco PostgreSQL, com as mesmas tabelas, e pode ser publicado sem custo para testes na Vercel (aplicação) com o Supabase (banco).

O escopo funcional é a etapa 7 do [roadmap](../../docs/roadmap.md), que já foi entregue pelo par Spring + Angular. Ficam fora: backup e importação, relatórios avançados (etapa 11), pagamento real (etapa 13), lembretes e uso offline na web. As regras de negócio continuam em [docs/](../../docs/) e na [especificação da API](../../backend-api/docs/especificacao.md); este plano não as repete.

## 2. Decisões

Confirmadas: D1, D2, D3 e D4 seguem a coluna *Recomendação*.

| # | Decisão | Recomendação | Alternativa |
|---|---|---|---|
| D1 | Contrato da API | **Manter `/api/v1/...` idêntico**: mesmos caminhos, corpos, códigos de erro (`code` no Problem Details) e cookie de refresh. Assim o Android e a coleção Bruno (`requests/`) podem apontar para o Next.js sem mudanças, e a coleção serve de teste de paridade. | Contrato livre, só para a web. É mais simples, mas o Android ficaria preso ao Spring. |
| D2 | Sincronização (`/sync/changes`, usada só pelo Android) | **Fase posterior (F6)**, depois de a web funcionar na Vercel. | Incluir já, ou não implementar. |
| D3 | Relação com o Spring | **Coexistir**: o Spring continua sendo a referência, e o Next.js é uma alternativa de deploy gratuito. Cada um usa o próprio banco; não apontar os dois para o mesmo banco ao mesmo tempo, porque as tarefas agendadas rodariam em dobro. | Substituir o Spring quando houver paridade. |
| D4 | Componentes de interface | **CSS Modules + variáveis CSS da identidade visual + Radix UI Primitives** (diálogo, menu, checkbox, tooltip) pela acessibilidade, sem tema de terceiros. Fica mais próximo do desenho, que não usa sombras nem elevação. | Tailwind + shadcn/ui: mais rápido de montar, mas acrescenta Tailwind e uma camada de código copiado. |

Decisões que proponho sem pedir escolha, porque decorrem de "mesmas tabelas":

- **Autenticação própria sobre `app.user_account`**, e não o Supabase Auth, que grava em `auth.users`. As senhas do Spring são BCrypt (`$2a$`) e são verificadas pelo `bcryptjs`, então contas migradas continuam entrando. O fluxo é o mesmo de hoje: access token JWT de 15 minutos em memória e refresh token rotativo, com hash em `app.refresh_token`, em cookie `HttpOnly`, `Secure`, `SameSite=Strict`. Com web e API na mesma origem da Vercel, o cookie funciona sem a separação `app.`/`api.`.
- **O esquema continua sendo das migrações Flyway de `backend-api/`.** Elas são aplicadas no Supabase pela CLI oficial do Flyway (imagem Docker `flyway/flyway`), o que mantém `flyway_schema_history` compatível com o Spring. O Next.js nunca altera o esquema. Uma mudança de esquema nova continua sendo uma migração `V15__...` em `backend-api/`, aplicada aos dois.
- **O schema `app` é mantido.** De quebra, a Data API do Supabase não o expõe, porque só publica `public`. Mesmo assim, o plano inclui ativar RLS sem políticas nas tabelas de `app`, como defesa extra, se isso não atrapalhar o acesso pelo usuário do banco.

## 3. Pilha proposta

| Item | Escolha | Motivo |
|---|---|---|
| Framework | Next.js (versão estável atual), App Router, TypeScript estrito, criado com `create-next-app` | Front e back no mesmo projeto e deploy nativo na Vercel. |
| API | Route Handlers em `src/app/api/v1/**/route.ts` | Reproduzem os endpoints REST do Spring (D1). |
| Telas | Componentes cliente consumindo a própria `/api/v1`, como o Angular faz hoje | Paridade com a web atual e um único caminho para as regras: a API. |
| Banco | `postgres` (postgres.js) + Drizzle ORM, com o esquema gerado por introspecção (`drizzle-kit pull`) e sem migrações do Drizzle | Tipos derivados das tabelas reais. Suporta `FOR UPDATE`, `SKIP LOCKED` e nível de isolamento por transação. |
| Validação | Zod | Valida corpos e query strings e produz `VALIDATION_FAILED` no formato atual. |
| Tokens | `jose` (JWT HS256) | Funciona no runtime Node da Vercel e não depende de módulo nativo. |
| Senhas | `bcryptjs` | Compatível com os hashes do Spring e sem binário nativo. |
| E-mail | `nodemailer` por SMTP configurável; MailHog local, um provedor gratuito com SMTP no deploy | Mesmo modelo de variáveis `MAIL_*` do Spring. |
| ZIP da LGPD | `fflate` | Pequeno e sem dependências. |
| Datas e fusos | `Intl` nativo (data local por fuso, limite UTC+14), em funções puras testadas | Evita uma biblioteca de datas. |
| Testes | Vitest (unidade e integração) + Testcontainers for Node (`@testcontainers/postgresql`) aplicando as mesmas migrações | Os limites, a concorrência e a remoção exigem PostgreSQL real, como no Spring. |
| E2E | Playwright, numa fase posterior | Já previsto na especificação web e ainda não configurado. |

Cada biblioteca acima substitui algo que o Spring ou o Angular faziam. Nenhuma entra sem uso.

## 4. Organização

```
web-app-nextjs/
  AGENTS.md, CLAUDE.md, README.md, docs/
  src/
    domain/       regras puras portadas de api/domain (planos, limites, registros, assinatura, perfil, versão)
    server/
      db/         conexão, esquema introspectado, transações
      auth/       tokens, cookie, senha, códigos de e-mail
      services/   casos de uso por área (habits, logs, plan, subscription, data-export, account, report, sync)
      http/       Problem Details, autenticação da requisição, validação
      mail/, payment/ (PaymentGateway + SimulatedPaymentGateway)
    app/
      api/v1/...  route handlers finos que chamam server/services
      api/cron/...  tarefas agendadas protegidas por CRON_SECRET
      (acesso)/entrar, cadastro, confirmar-email, ...   (app)/hoje, habitos, registros, mais, assinatura, escolher-habito
    features/     componentes das telas por área (portados de web-app/src/app/features)
    shared/       componentes visuais reutilizáveis e tema
  test/           integração com PostgreSQL
```

As regras ficam em `domain/` e `server/services/`, nunca em route handlers nem em componentes, seguindo o [AGENTS.md raiz](../../AGENTS.md).

## 5. Restrições do ambiente gratuito e como lidar

| Restrição | Impacto | Solução proposta |
|---|---|---|
| Cron da Vercel no Hobby: no máximo uma execução por dia, com horário aproximado | O Spring processa assinaturas a cada hora e recupera exportações a cada 5 minutos | **Duas rotas de cron com frequência configurável**: `/api/cron/subscriptions` (renovação e expiração de assinaturas) e `/api/cron/maintenance` (remoção de hábitos ocultados, limpeza e recuperação de exportações, limpeza de marcações de sincronização). A frequência de cada uma fica numa linha do `vercel.json` (`crons[].schedule`), documentada no README. A Vercel lê esse arquivo no deploy e não aceita a agenda por variável de ambiente. No Hobby, o intervalo mínimo é diário; intervalos maiores (a cada 2 dias, semanal) são aceitos. Na fase de testes, uma assinatura vencida pode demorar até o próximo ciclo para mudar de plano; não há processamento a cada requisição. |
| Funções sem threads em segundo plano | A geração assíncrona da exportação LGPD | A solicitação responde `202` e gera o ZIP em `after()` do Next.js. Se a geração se perder, o cron diário e a própria consulta de andamento retomam as pendentes antigas, com o mesmo `FOR UPDATE SKIP LOCKED`. |
| Pooler do Supabase em modo transação | Prepared statements não são suportados | `prepare: false` no postgres.js e conexão pelo pooler. Na fase 1, um teste confirma que `FOR UPDATE` e `REPEATABLE READ` funcionam dentro de uma transação nesse modo. |
| Supabase gratuito pausa após cerca de 1 semana sem atividade no banco | O ambiente de testes "dorme" | O cron diário já gera atividade. A reativação é manual pelo painel. Documentar isso no README. |
| Duração máxima de função (300 s no Hobby) | Exportações muito grandes | Folgado para o volume de testes. O limite fica registrado no README. |
| Limite de requisições (Bucket4j ou infraestrutura) | O Spring delega à infraestrutura | Fora do escopo inicial, como hoje. Fica registrado como ponto aberto. |

## 6. Fases, dependências e paralelismo

**Modelo de execução:** cada fase é executada por um agente separado, na sua própria worktree e branch do Git, com um resumo próprio (escopo, arquivos, critérios de pronto). O agente termina com testes executados e commits atômicos em inglês na sua branch, sem push. Esta sessão apenas orquestra: dispara as fases (em paralelo quando a tabela permite), confere o resultado de cada uma (diff, testes, critérios, segurança), mescla a branch em `main` e dá push. A revisão humana é feita depois, pelo histórico do Git. Fases paralelas mexem só nos próprios arquivos.

| Fase | Situação |
|---|---|
| F0 | concluída (mesclada em `main`) |
| F7 | concluída: [migracao-infraestrutura.md](migracao-infraestrutura.md) |
| F1 | concluída |
| F5a | concluída |
| F2 | concluída |
| F5b | concluída (partes 1 e 2) |
| F3 | concluída |
| F4 | concluída (assinatura, escolha, remoção, LGPD, tarefas agendadas) |
| Paridade e revisão de segurança | concluídas: coleção Bruno comparada com o Spring, teste de ponta a ponta no navegador, achados de segurança corrigidos; diferenças restantes no README |
| Limite de tentativas de login e cadastro | risco aceito em 23/12/2026 na fase de testes (igual ao Spring); reavaliar antes de abrir ao público (opção: regra de limite do firewall da Vercel) |
| F6 | pendente (após o deploy) |

| Fase | Entrega | Depende de | Paralela a |
|---|---|---|---|
| **F0. Base** | `create-next-app` em `web-app-nextjs/`; `AGENTS.md`, `CLAUDE.md` e `README.md` da pasta; linha nova na tabela do `AGENTS.md` raiz e nos comandos do `CLAUDE.md` raiz; conexão ao PostgreSQL do `compose.yaml`; migrações aplicadas pelo Flyway; `drizzle-kit pull`; Vitest e Testcontainers funcionando; tratador Problem Details | — | — |
| **F1. Domínio** | Porte de `api/domain/*` (limites por plano, política de registros e datas, período de assinatura, perfil, versão) com os testes unitários equivalentes aos do Java | F0 | F2 |
| **F2. Autenticação e conta** | register (com aceite dos termos), login, refresh, logout, confirmação de e-mail e recuperação de senha com códigos de 5 dígitos e os limites de envio, `/me`, `/me/password`, `DELETE /me`; e-mail após o commit; testes de integração | F0 | F1 |
| **F3. Hábitos, registros e plano** | `/habits` (CRUD, arquivar e reativar), `/habits/{id}/logs` com `PUT` idempotente e `version`, `/me/plan`, `/reports/daily`, histórico de metas, `change_seq` e marcações; limites com `SELECT ... FOR UPDATE`; testes de concorrência | F1, F2 | F5a |
| **F4. Assinatura, escolha e LGPD** | `/me/subscription` (assinar, cancelar, retomar) com `SimulatedPaymentGateway`; `/me/active-habit`; bloqueio `ACTIVE_HABIT_CHOICE_REQUIRED`; ocultação e remoção após 3 meses; `/me/data-requests` com ZIP e CSV iguais aos atuais; rota de cron | F3 | F5b |
| **F5. Interface** | (a) tema, layout responsivo, cliente da API, autenticação no navegador e telas de acesso; (b) Hoje, Hábitos, Registros, Mais, Assinatura e escolha do hábito, portados do Angular com o mesmo comportamento e acessibilidade | F2 (contrato já definido pelo Spring) | F3, F4 |
| **F6. Sincronização** (após o deploy da web, conforme D2) | `GET` e `POST /sync/changes`, com o contrato da seção 13 da especificação da API | F4 | — |
| **F7. Planejamento da migração de infraestrutura** | Documento de planejamento, sem executar nada (ver seção 6.1) | F0 (pode começar cedo) | F1 a F5 |

### 6.1 F7: planejamento da migração AWS → Vercel + Supabase

Resultado: `web-app-nextjs/docs/migracao-infraestrutura.md`, com o passo a passo que será executado depois, com sua autorização a cada ação externa. Deve cobrir:

1. **Inventário do que existe hoje na AWS** (pilha de [deploy/aws-stack.yaml](../../deploy/aws-stack.yaml), criada por `deploy/setup-aws.sh`): instância EC2, Elastic IP, security group, key pair, orçamento (Budget), parâmetros e o que mais a conta mostrar (SES, se usado). A lista é lida da conta, não só do template.
2. **Cópia dos dados antes de desligar:** `pg_dump` do PostgreSQL da EC2 e restauração no Supabase, se houver dados de teste a manter (decisão sua no momento).
3. **Desprovisionamento da AWS:** exclusão da pilha CloudFormation, conferência de recursos que sobram (Elastic IP solto cobra, snapshots, identidades SES) e do orçamento.
4. **Provisionamento do Supabase:** projeto, região, senha do banco, aplicação das migrações Flyway, string de conexão do pooler.
5. **Provisionamento e configuração da Vercel:** projeto ligado ao repositório com raiz `web-app-nextjs/`, variáveis de ambiente (seção 7), `CRON_SECRET`, agendas do `vercel.json`, SMTP gratuito (o Brevo já usado hoje é candidato).
6. **Domínio:** registros DNS indicados pela Vercel para o domínio (registro A ou CNAME), remoção do registro A que aponta para o Elastic IP, emissão do HTTPS pela Vercel, ajuste de `WEB_BASE_URL` e dos links nos e-mails, SPF/DKIM do remetente.
7. **Ordem de virada e volta atrás:** o que sobe primeiro, quando trocar o DNS, quanto tempo manter a AWS antes de excluir, como voltar se algo falhar.
8. **Atualização da documentação:** `deploy/README.md` e `AGENTS.md` raiz passam a apontar o novo ambiente.

**Paridade:** ao fim de F4, a coleção Bruno de `requests/` roda contra o Next.js local com um ambiente próprio, e as diferenças viram correções ou divergências documentadas.

## 7. Segurança (vale para todas as fases)

- **Banco:** toda consulta passa pelo Drizzle ou pelo template `sql` do postgres.js, que parametrizam os valores. É proibido montar SQL concatenando texto vindo da requisição; `sql.raw`, `sql.unsafe` e afins só com textos fixos do código (por exemplo, os arquivos de migração nos testes). Ordenação e filtros dinâmicos usam listas fechadas de colunas.
- **Paridade de erros:** como o Spring, um campo com tipo JSON errado (texto no lugar de número, por exemplo) responde `400` `HTTP_400`; só a quebra de uma regra (tamanho, formato, faixa) responde `VALIDATION_FAILED`. Métodos não suportados respondem Problem Details `HTTP_405`.
- **Entrada:** todo corpo, query string, parâmetro de rota e cabeçalho usado é validado com Zod antes de chegar ao serviço: UUIDs, datas, fusos (com `parseZoneId` de `src/domain/time`, que reproduz os ids aceitos pelo Java), tamanhos de texto da especificação da API e enums. O limite de 64 KB do corpo é aplicado antes de interpretar o JSON.
- **Autorização:** toda consulta é filtrada pela conta autenticada; nenhum endpoint aceita o dono como parâmetro. Testes de integração provam o isolamento entre contas.
- **Redirecionamentos e URLs:** o retorno após o login só aceita caminhos internos (começam com `/` e não com `//` nem `/\`). Links de e-mail são montados só a partir de `WEB_BASE_URL`, com `URLSearchParams`.
- **Interface:** nada de `dangerouslySetInnerHTML`; textos do usuário são sempre renderizados como texto. CSP restritiva, `X-Content-Type-Options`, `Referrer-Policy`, `frame-ancestors 'none'` e HSTS no `next.config`.
- **Sessão:** JWT só com `HS256` fixado na verificação; segredo de pelo menos 32 bytes; refresh token aleatório guardado só como hash; comparação em tempo constante para hashes, códigos e `CRON_SECRET`; cookie `HttpOnly`, `Secure`, `SameSite=Strict`; `X-Refresh-Request: true` exigido no refresh e logout por cookie.
- **Arquivos gerados:** CSV com proteção contra fórmulas, como já especificado; nomes de arquivo de download fixos, nunca derivados da entrada.
- **Comandos e e-mail:** nenhuma execução de processo com entrada do usuário. O e-mail usa o nodemailer, sem montar cabeçalhos à mão.
- **Logs e segredos:** sem senhas, tokens, códigos, e-mails completos ou conteúdo de hábitos nos logs. Segredos só por variáveis de ambiente, validadas na inicialização. Respostas de erro não expõem pilha nem SQL.
- **Dependências:** preferir bibliotecas maduras e amplamente usadas (Drizzle, postgres.js, Zod, jose, bcryptjs, nodemailer, fflate, Radix). Cada dependência nova é justificada no commit. `npm audit` é executado ao fim de cada fase.

## 8. Variáveis de ambiente previstas

`DATABASE_URL` (pooler do Supabase em modo transação no deploy), `DATABASE_POOL_MAX`, `MIGRATION_DATABASE_URL` (conexão de sessão para o Flyway: direta ou pooler de sessão, porta 5432), `SECURITY_JWT_SECRET`, `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`, `WEB_BASE_URL`, `SUBSCRIPTION_PERIOD`, `SYNC_TOMBSTONE_RETENTION`, `CRON_SECRET` e `ADMIN_EMAILS`, se a documentação OpenAPI for portada. Nenhum valor entra no repositório; o README traz só um `.env.example` sem segredos.

## 9. Pontos abertos (não bloqueiam o início)

- Provedor SMTP gratuito para o deploy de testes. A escolha fica para a F7 (o Brevo, já usado na AWS, é o candidato natural).
- Documentação OpenAPI. O Spring gera a dele com o springdoc; no Next.js, proponho deixar a do Spring como referência e não gerar outra por enquanto.
- O aviso dos termos de uso sobre a fase de testes continua valendo no deploy gratuito.
- No deploy aberto, qualquer pessoa obtém o premium simulado sem pagar. Abrir o deploy ao público é uma decisão consciente, conforme o [roadmap](../../docs/roadmap.md#pagamento-simulado).
- A seção 8 dos termos de uso cita a AWS e servidores nos EUA. Com Vercel e Supabase, o texto e a `TERMS_VERSION` (API, web e Android) precisam mudar antes da virada de infraestrutura.
