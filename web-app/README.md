# Pequenos Passos — aplicação web

Interface Angular para acompanhar hábitos de uma conta pela API do Pequenos Passos. A aplicação é sempre online e não mantém dados de hábitos no navegador.

## Requisitos

- Node.js e npm compatíveis com Angular CLI 21.
- API e PostgreSQL locais iniciados conforme `../backend-api/README.md`.

## Executar localmente

Na pasta `web-app`, instale as dependências e inicie o servidor de desenvolvimento:

```powershell
npm install
npm start
```

Abra `http://localhost:4200`. O servidor de desenvolvimento encaminha `/api` para `http://localhost:8080`; a API deve permitir cookies locais HTTP (`SECURE_COOKIES=false`). O access token fica apenas em memória e a sessão é renovada pelo cookie `HttpOnly` da API.

Ao executar a API localmente, inclua `CORS_ALLOWED_ORIGINS=http://localhost:4200` no ambiente dela. Mesmo com o proxy local, o servidor API valida a origem do navegador encaminhada na requisição.

## Compilar

```powershell
npm run build
```

Os arquivos de produção são gerados em `dist/pequenos-passos-web`. A hospedagem e o domínio ainda não foram escolhidos; em produção, web e API devem compartilhar o mesmo domínio principal e usar HTTPS, conforme `docs/especificacao.md`.

## Organização

- `src/app/core`: autenticação, guardas, interceptador HTTP e modelos da API.
- `src/app/features`: `auth`, `today`, `habits`, `records`, `more` e `subscription`, além do cliente da API (`feature-api.service.ts`).
- `src/app/shared`: navegação e componentes compartilhados.
- `src/proxy.conf.json`: encaminhamento local da API.

O cliente HTTP está tipado manualmente a partir do contrato atual. O cadastro envia por e-mail um código de 5 números (com link que já preenche e-mail e código) para a confirmação, obrigatória antes do primeiro login, e a recuperação de senha usa o mesmo tipo de código. Localmente, as mensagens aparecem no MailHog (http://localhost:8025).
