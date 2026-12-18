# Imagem da aplicação web para o ambiente de testes (ver deploy/README.md).
# Compila o Angular e entrega os arquivos com o Caddy, que também
# encaminha /api para a API. A configuração do Caddy vem de deploy/Caddyfile.

FROM node:22 AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM caddy:2
COPY --from=build /src/dist/pequenos-passos-web/browser /srv
