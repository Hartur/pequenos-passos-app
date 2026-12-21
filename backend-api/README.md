# API Pequenos Passos

API REST do MVP web do Pequenos Passos. O contrato OpenAPI é gerado do código pelo SpringDoc e fica em `/api/v1/api-docs`; a interface Swagger fica em `/api/v1/docs`. Os dois só abrem para administradores (veja `ADMIN_EMAILS` abaixo).

## Requisitos

- JDK 25.
- PostgreSQL 18, ou versão compatível com os tipos e migrações usados.
- Docker disponível para os testes de integração com Testcontainers.

## IntelliJ IDEA Community

1. Abra a pasta `backend-api` no IntelliJ ou abra o `pom.xml` e escolha **Open as Project**. Aguarde a importação do Maven.
2. Em **File > Project Structure**, selecione um JDK 25 para o projeto e para o SDK do módulo.
3. Na raiz do repositório, inicie o PostgreSQL e o MailHog com `docker compose up -d`.
4. Selecione **Pequenos Passos API** na lista de execução e clique em **Run**. A configuração usa a classe principal e as variáveis locais de desenvolvimento; não reutilize sua chave JWT fora da máquina local.

O arquivo `.run/Pequenos Passos API.run.xml` contém uma configuração de aplicação Java compatível com a edição Community. Ela fica disponível ao abrir `backend-api` como projeto.

## Configuração local

O arquivo `compose.yaml`, na raiz do repositório, inicia o PostgreSQL 18 e o MailHog para desenvolvimento local. Execute na raiz:

```sh
docker compose up -d
```

O volume nomeado mantém os dados entre reinicializações. Para parar o banco sem apagar os dados, execute `docker compose down`; para apagar também os dados locais, use `docker compose down --volumes`. A senha configurada no Compose (`pequenos_passos_local`) é exclusiva para desenvolvimento local; não a use em produção.

O MailHog recebe SMTP na porta `1025`; consulte as mensagens capturadas em [http://localhost:8025](http://localhost:8025). A configuração padrão da API aponta para `localhost:1025`, sem autenticação ou TLS, apropriada apenas para desenvolvimento. Se a API também estiver em um container no Compose, configure `MAIL_HOST=mailhog`.

```powershell
$env:DB_URL = 'jdbc:postgresql://localhost:5432/pequenos_passos'
$env:DB_USERNAME = 'pequenos_passos'
$env:DB_PASSWORD = 'pequenos_passos_local'
$env:SECURITY_JWT_SECRET = 'chave-base64-com-no-minimo-32-bytes-aleatorios'
$env:SECURE_COOKIES = 'false' # somente para desenvolvimento local por HTTP
$env:CORS_ALLOWED_ORIGINS = 'http://localhost:4200'
```

No Linux ou macOS (bash), a partir de `backend-api`:

```sh
export DB_USERNAME=pequenos_passos
export DB_PASSWORD=pequenos_passos_local
export SECURITY_JWT_SECRET="$(openssl rand -base64 32)"
export SECURE_COOKIES=false # somente para desenvolvimento local por HTTP
export CORS_ALLOWED_ORIGINS=http://localhost:4200
sh mvnw verify
sh mvnw spring-boot:run
```

Gere `SECURITY_JWT_SECRET` com uma fonte criptograficamente segura, por exemplo `openssl rand -base64 32`. A API recusa iniciar sem uma chave Base64 válida de pelo menos 256 bits. Em produção, injete a chave pelo gerenciador de segredos e mantenha `SECURE_COOKIES=true`.

`CORS_ALLOWED_ORIGINS` é uma lista separada por vírgulas de origens exatas, incluindo esquema e porta, sem caminhos. Quando omitida ou vazia, nenhuma origem cross-origin é liberada. Não use `*`; credenciais de cookie são habilitadas somente para a allowlist configurada. A origem oficial da aplicação web ainda deve ser definida no ambiente de hospedagem.

Configurações adicionais:

| Variável | Padrão | Uso |
|---|---|---|
| `PAYMENT_PROVIDER` | `simulated` | O único provedor disponível no MVP; sempre aprova sem cobrança. |
| `SUBSCRIPTION_PERIOD` | `30d` | Duração técnica configurável da assinatura simulada. |
| `SYNC_TOMBSTONE_RETENTION` | `P90D` | Por quanto tempo as marcações de remoção (exclusão e ocultação) ficam disponíveis aos aparelhos; depois, uma tarefa diária as remove e marcadores de sincronização anteriores passam a pedir nova leitura completa. |
| `MAIL_HOST`, `MAIL_PORT` | `localhost`, `1025` | Servidor SMTP; localmente, use o MailHog do Compose. |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | vazios | Credenciais SMTP, quando necessárias. |
| `MAIL_SMTP_AUTH`, `MAIL_SMTP_STARTTLS` | `false` | Ativa autenticação e STARTTLS no transporte SMTP. |
| `MAIL_FROM` | `no-reply@pequenos-passos.app` | Remetente das mensagens de confirmação e de recuperação. |
| `WEB_BASE_URL` | `http://localhost:4200` | URL base dos links de confirmação de e-mail e de redefinição de senha. |
| `DB_URL` | `jdbc:postgresql://localhost:5432/pequenos_passos` | JDBC do PostgreSQL. |
| `DB_USERNAME`, `DB_PASSWORD` | sem valor padrão | Credenciais do banco. |
| `ADMIN_EMAILS` | vazio | E-mails, separados por vírgula, das contas administradoras: só elas veem a documentação OpenAPI, com o e-mail e a senha da conta, e precisam ter o e-mail confirmado. Vazio: ninguém vê. |

Flyway cria e atualiza o schema `app`. O Hibernate usa `ddl-auto=validate` e não altera tabelas fora das migrações versionadas em `src/main/resources/db/migration`.

## Executar

No PowerShell:

```powershell
cd backend-api
.\mvnw.cmd verify
.\mvnw.cmd spring-boot:run
```

O health check público do Actuator fica em `/actuator/health`. O restante da API exige access token Bearer, exceto cadastro, confirmação de e-mail, login, recuperação de senha, refresh/logout. A documentação OpenAPI pede, pela janela de login do navegador (HTTP Basic), o e-mail e a senha de uma conta administradora; uma conta comum recebe `403`.

Cadastro e login recebem `clientType` (`WEB` ou `ANDROID`; omissão equivale a `WEB`). As respostas entregam o access token no JSON. Navegadores que enviam `Origin` recebem o refresh token somente em cookie `HttpOnly`, `SameSite=Strict` e `Secure` conforme `SECURE_COOKIES`; Android nativo sem `Origin` recebe-o no corpo. Refresh/logout do navegador enviam o cookie e `X-Refresh-Request: true`; Android envia o refresh token no corpo.

## Recursos do MVP

- Cadastro com confirmação de e-mail, login, refresh rotativo, logout, recuperação e troca de senha, perfil e exclusão de conta.
- Consulta de plano e limites, hábitos, registros idempotentes e relatório diário.
- Assinatura Premium simulada, cancelamento/retomada e transição para o plano gratuito.
- Solicitação, consulta e download dos próprios dados em ZIP com CSVs.

A confirmação de e-mail e a recuperação de senha enviam mensagens por SMTP (localmente, para o MailHog). Os avisos de remoção por e-mail ainda não são implementados. Foto e preferências de perfil estão fora do contrato atual.

Sincronização Android, backups/importação, relatórios avançados, notificações push, autenticação por provedores externos e pagamentos reais não fazem parte desta etapa. O limite total de hábitos armazenados e a origem CORS de produção precisam ser definidos antes de abertura pública. Contas online e procedimento LGPD também devem passar pela revisão jurídica indicada na documentação do produto.

## Organização do código

- `api` por recurso (`account`, `auth`, `habit`, `habitlog`, `plan`, `report`, `subscription`, `dataexport`): controladores e contratos HTTP.
- `domain`: políticas e enums sem dependência de persistência para regras centrais.
- Repositórios JPA e entidades ficam próximos ao recurso a que pertencem.
- Migrações Flyway em `src/main/resources/db/migration`.
- Testes unitários e de integração em `src/test/java`; integrações usam PostgreSQL Testcontainers.
