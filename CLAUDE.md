# CLAUDE.md

@AGENTS.md

As regras do projeto ficam no `AGENTS.md`, importado acima. Este arquivo acrescenta só o que ajuda o Claude Code a trabalhar no repositório; não copie regras para cá. Cada pasta de aplicação tem um `CLAUDE.md` que importa o `AGENTS.md` dela.

## Comandos

| Onde | Comando | Para |
|---|---|---|
| raiz | `docker compose up -d` | PostgreSQL (5432) e MailHog (SMTP 1025, interface em http://localhost:8025) |
| `backend-api/` | `sh mvnw verify` | compilar e testar (os testes de integração usam Testcontainers e exigem Docker) |
| `backend-api/` | `sh mvnw spring-boot:run` | executar a API na porta 8080 ([variáveis de ambiente](backend-api/README.md#configuração-local)) |
| `web-app/` | `npm install` | instalar dependências |
| `web-app/` | `npm start` | servidor em http://localhost:4200, com `/api` encaminhado para a porta 8080 |
| `web-app/` | `npm test -- --watch=false` | testes unitários (Vitest) |
| `web-app/` | `npm run build` | build de produção |
| `android-app/` | `./gradlew build` | compilar, testar e rodar o lint (JDK e Android SDK instalados; `local.properties` com `sdk.dir`) |
| `android-app/` | `./gradlew test` | testes unitários |

## Cuidados

- `backend-api/mvnw` está versionado sem permissão de execução: `./mvnw` falha no Linux. Use `sh mvnw`.
- angular-eslint e Playwright constam na especificação da web, mas ainda não estão configurados. Não há lint nem teste de ponta a ponta para executar.
- Para criar commits com separação lógica, siga [.agents/skills/commit-changes/SKILL.md](.agents/skills/commit-changes/SKILL.md), somente quando o usuário pedir commits.
