# Migração da infraestrutura: AWS → Vercel + Supabase

**Situação:** planejamento (fase F7 do [plano](plano.md#61-f7-planejamento-da-migração-aws--vercel--supabase)), escrito em 22/12/2026. Nada foi executado: nenhum recurso de nuvem, registro DNS ou conta foi criado, alterado ou apagado.

Cada item marcado com **[autorização]** é uma ação externa (cria, altera, apaga ou cobra algo) e só é executado com a sua autorização explícita no momento. Os demais itens são leituras ou preparação local.

Convenções deste documento:

- `<REF>` é a referência do projeto Supabase; `<REGIAO_POOLER>` é o host do pooler mostrado no painel (por exemplo `aws-0-sa-east-1`); `<DOMINIO>` é o domínio próprio, se houver. Nenhum IP, ID de conta, e-mail ou segredo aparece aqui.
- Os nomes `db:migrate`, `/api/cron/subscriptions`, `/api/cron/maintenance`, `/actuator/health` e as variáveis de ambiente foram conferidos com o que foi construído (`package.json`, `src/server/env.ts`, `.env.example` e `vercel.json` da pasta) na fase de paridade. Se o código mudar, o [README](../README.md) é a referência.
- As instruções do repositório pedem consultar as skills da AWS pelo servidor MCP da AWS; ele não carregou nesta sessão, então os fatos da AWS abaixo vêm da documentação oficial citada.

## 1. Inventário atual

### 1.1 O que o template provisiona

A pilha [deploy/aws-stack.yaml](../../deploy/aws-stack.yaml), de nome padrão `pequenos-passos-teste` em `us-east-1` (variáveis `STACK_NAME` e `AWS_REGION` do [setup-aws.sh](../../deploy/setup-aws.sh)), cria:

| Recurso | Tipo | Observação para o desprovisionamento |
|---|---|---|
| Key pair `pequenos-passos` | `AWS::EC2::KeyPair` | Sem custo; apagado com a pilha. |
| Security group | `AWS::EC2::SecurityGroup` | 22 (um IP), 80, 443 TCP e 443 UDP. Sem custo. |
| Instância `t4g.small` Ubuntu 24.04 ARM | `AWS::EC2::Instance` | Disco raiz gp3 de 30 GiB, criptografado, `DeleteOnTermination: true`: **o banco e os backups em `~/backups` somem com a instância.** |
| Elastic IP | `AWS::EC2::EIP` | Cobrado sempre, associado ou não ([doc](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/elastic-ip-addresses-eip.html)). Liberado, não se recupera o mesmo endereço. |
| Budget mensal (condicional) | `AWS::Budgets::Budget` | Só existe se `BudgetEmail` foi informado. Budgets sem ações não têm custo ([preços](https://aws.amazon.com/aws-cost-management/aws-budgets/pricing/)). |

Fora do template, mas possíveis na conta: identidades e credenciais SMTP do SES (opção do [deploy/README.md](../../deploy/README.md#amazon-ses)), snapshots EBS feitos à mão, um budget criado pelo console e, se a máquina foi criada pelo caminho manual do README (passos 1 a 5), recursos equivalentes **sem pilha**. O template não cria grupos de logs do CloudWatch. O parâmetro SSM da AMI é público da AWS e não pertence à conta.

Dentro da máquina (pelo [compose.yaml](../../deploy/compose.yaml) e pelo `setup-aws.sh`): PostgreSQL 18 em contêiner (banco e usuário `pequenos_passos`, volume `postgres_data`), API Spring, Caddy com o certificado de `SITE_ADDRESS`, e um cron diário às 3h que grava `~/backups/pp-AAAA-MM-DD.sql.gz` (últimos 14 dias).

### 1.2 O que a conta mostrou

**Inventário parcial: baseado só no template.** As leituras falharam por credencial expirada:

| Comando | Resultado |
|---|---|
| `aws sts get-caller-identity --region us-east-1` | `aws: [ERROR]: Your session has expired. Please reauthenticate using 'aws login'.` |
| `aws cloudformation describe-stacks --region us-east-1 --stack-name pequenos-passos-teste` | mesmo erro |

As demais leituras não foram tentadas, porque usam a mesma credencial. Execute-as depois de `aws login --region us-east-1` (todas são somente leitura) e registre o resultado aqui, sem IDs nem IPs:

```bash
R=us-east-1; S=pequenos-passos-teste
aws sts get-caller-identity
aws cloudformation describe-stacks --region $R --stack-name $S --query 'Stacks[0].[StackStatus,Parameters[?ParameterKey==`BudgetEmail`].ParameterValue|[0]!='']'
aws cloudformation describe-stack-resources --region $R --stack-name $S --query 'StackResources[].[LogicalResourceId,ResourceType,ResourceStatus]' --output table
aws ec2 describe-instances --region $R --query 'Reservations[].Instances[].[Tags[?Key==`Name`].Value|[0],State.Name,InstanceType]' --output table
aws ec2 describe-addresses --region $R --query 'Addresses[].[Tags[?Key==`Name`].Value|[0],AssociationId!=null]' --output table
aws ec2 describe-volumes --region $R --query 'Volumes[].[Size,State,Attachments[0].State]' --output table
aws ec2 describe-snapshots --region $R --owner-ids self --query 'Snapshots[].[StartTime,VolumeSize,Description]' --output table
aws ec2 describe-key-pairs --region $R --query 'KeyPairs[].KeyName'
aws ec2 describe-security-groups --region $R --filters Name=group-name,Values='*pequenos*' --query 'SecurityGroups[].GroupName'
aws budgets describe-budgets --account-id "$(aws sts get-caller-identity --query Account --output text)" --query 'Budgets[].[BudgetName,BudgetLimit.Amount]'
aws sesv2 list-email-identities --region $R
aws route53 list-hosted-zones --query 'HostedZones[].Name'
aws logs describe-log-groups --region $R --query 'logGroups[].logGroupName'
```

Para não deixar nada de fora, repita `describe-instances`, `describe-addresses`, `describe-volumes`, `describe-snapshots` e `sesv2 list-email-identities` nas outras regiões habilitadas (`aws ec2 describe-regions --query 'Regions[].RegionName'`), e confira em *Billing and Cost Management → Cost Explorer*, agrupado por serviço e região, o que cobrou no último mês.

## 2. Cópia dos dados (opcional)

Decisão sua no momento: **manter os dados de teste** (caminho A) ou **começar vazio** (caminho B). Nunca os dois: aplicar o Flyway e depois restaurar o dump completo causa conflito, porque o dump já traz as tabelas e `app.flyway_schema_history` (o Flyway usa `schemas: app` em `backend-api/src/main/resources/application.yml`).

As migrações não usam extensões (só `CREATE SCHEMA IF NOT EXISTS app` e tabelas), então nada precisa ser habilitado no Supabase antes. Os ZIPs de exportação da LGPD ficam no próprio banco (`app.data_export_request.file_bytes`), sem arquivos no disco da EC2.

### Caminho A: manter os dados

1. Na EC2, confirme que o banco está na última migração (hoje `V14`): `sudo docker compose exec -T database psql -U pequenos_passos -d pequenos_passos -c 'select max(version::int) from app.flyway_schema_history where success'`. Se estiver atrás, rode `bash deploy/setup-aws.sh atualizar` antes **[autorização]**.
2. **Congele as escritas** para o dump ser o estado final: `cd ~/pequenos-passos-app/deploy && sudo docker compose stop api` **[autorização]** (o site fica fora do ar até a virada).
3. Gere o dump só do schema `app`, sem dono nem permissões, no formato custom:

   ```bash
   sudo docker compose exec -T database pg_dump -U pequenos_passos -d pequenos_passos -n app --no-owner --no-privileges -Fc > ~/pp-final.dump
   ```

4. Copie para o seu computador e guarde também os backups diários:

   ```bash
   mkdir -p backup-aws
   scp ubuntu@<ELASTIC_IP>:pp-final.dump backup-aws/
   scp 'ubuntu@<ELASTIC_IP>:backups/*.sql.gz' backup-aws/
   ```

   Os arquivos contêm dados pessoais: guarde-os fora do repositório e apague-os quando não forem mais necessários.
5. Restaure num projeto Supabase **vazio** (seção 4, antes do `db:migrate`), pelo pooler em modo sessão (IPv4; veja 4.2), com um cliente da mesma versão do dump:

   ```bash
   docker run --rm -it -v "$PWD/backup-aws:/b:ro,z" postgres:18 \
     pg_restore --no-owner --no-privileges --exit-on-error \
     -d "postgresql://postgres.<REF>@<REGIAO_POOLER>.pooler.supabase.com:5432/postgres" /b/pp-final.dump
   ```

   A senha é pedida no terminal; não a coloque na linha de comando nem no histórico.
6. Rode `npm run db:migrate -- info` com `MIGRATION_DATABASE_URL` apontando para o Supabase (veja 4.3) e confirme que o Flyway mostra `V1` a `V14` como `Success` e nada pendente; depois `validate`.
7. Confira contagens: `select count(*) from app.user_account; select count(*) from app.habit;` nos dois lados.

Compatibilidade de versão: o dump vem do PostgreSQL 18; projetos novos do Supabase parecem usar o 17 por padrão ([changelog](https://supabase.com/changelog/46080-self-hosted-supabase-upgrading-from-pg-15-to-17-breaking-change)), o que **não confirmei numa página oficial do serviço hospedado**. Veja a versão no painel do projeto. O `pg_restore` 18 restaurando num servidor 17 costuma funcionar para um schema simples como este; se falhar por algum `SET` desconhecido, gere um dump em texto (`-Fp`), remova a linha e restaure com `psql` da imagem `postgres:18`.

### Caminho B: começar vazio

Pule esta seção e aplique as migrações (4.3). As contas de teste precisam ser recriadas, e quem tinha conta é avisado pelo canal que você usa com os testadores.

## 3. Desprovisionamento da AWS

**Quando:** só depois de a Vercel estar estável no domínio final (seção 7). Janela de volta atrás recomendada: **7 dias** com a instância **parada** (Stop). Parada, ela deixa de cobrar as horas da máquina, mas o disco gp3 de 30 GiB e o Elastic IP continuam cobrando ([README](../../deploy/README.md#custos), [doc do EIP](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/elastic-ip-addresses-eip.html)). Se não houver nada a preservar, a janela pode ser encurtada.

Ordem segura:

1. Confirme que o dump final e os backups (2.A.4) estão no seu computador e abrem: `docker run --rm -v "$PWD/backup-aws:/b:ro,z" postgres:18 pg_restore -l /b/pp-final.dump | head`.
2. Opcional: snapshot EBS do disco raiz como segurança extra **[autorização]**. Tem custo de armazenamento próprio e **não** é apagado com a pilha; anote para apagar no passo 6.
3. Pare a instância durante a janela **[autorização]**: `aws ec2 stop-instances --region us-east-1 --instance-ids <ID>`.
4. Fim da janela. Antes de liberar o Elastic IP, confirme que **nenhum registro DNS** (A, SPF ou outro) ainda aponta para ele: um IP liberado pode ser entregue a outro cliente da AWS, e um registro esquecido vira risco de tomada do domínio. Se a pilha existe (1.2): `aws cloudformation delete-stack --region us-east-1 --stack-name pequenos-passos-teste` e `aws cloudformation wait stack-delete-complete ...` **[autorização]**. Isso encerra a instância e apaga o disco, libera o Elastic IP e apaga o security group, o key pair e o budget da pilha.
   Se **não** existe pilha (máquina criada pelo console): encerre a instância, libere o Elastic IP, apague o security group e depois o key pair, nessa ordem **[autorização a cada um]**.
   Se a exclusão falhar (`DELETE_FAILED`), leia o evento com `describe-stack-events` antes de qualquer outra ação.
5. Repita as leituras de 1.2 em todas as regiões e confirme que não sobrou Elastic IP, volume `available`, snapshot, instância nem security group do projeto.
6. Apague o que sobrar **[autorização a cada um]**: snapshots manuais, identidades e usuário IAM de SMTP do SES (se usados), grupos de logs que não sejam do sistema.
7. Budget: se foi criado pelo console, pode ficar (não cobra) como alarme de qualquer cobrança residual; apague depois de um mês sem custos **[autorização]**.
8. Um mês depois, confira a fatura em Cost Explorer: o esperado é zero.

## 4. Provisionamento do Supabase (plano Free)

Fatos do plano Free ([preços](https://supabase.com/pricing)): 500 MB de banco por projeto, 2 projetos ativos, 5 GB de egress, **sem backups automáticos**, pausa após 1 semana sem atividade.

### 4.1 Projeto

1. Crie a conta e o projeto **[autorização]**, nome `pequenos-passos-teste`.
2. Região: **South America (São Paulo), `sa-east-1`**, a mais próxima dos usuários no Brasil ([regiões](https://supabase.com/docs/guides/platform/regions)). A região **não pode ser trocada** depois.
3. Senha do banco: gere no próprio formulário ou com `openssl rand -base64 24 | tr -d '/+='` (sem caracteres que precisem de escape na URL). Guarde-a no seu gerenciador de senhas; ela não vai para o repositório nem para o chat.
4. Não use o Supabase Auth nem a Data API: a autenticação é própria sobre `app.user_account` e a Data API só expõe `public` ([plano](plano.md#2-decisões)).

### 4.2 Conexões ([doc](https://supabase.com/docs/guides/database/connecting-to-postgres))

| Uso | Conexão | Host e porta | Usuário |
|---|---|---|---|
| Migrações, dump e restore a partir do seu computador | **Pooler, modo sessão** (IPv4 em todos os planos) | `<REGIAO_POOLER>.pooler.supabase.com:5432` | `postgres.<REF>` |
| Alternativa para o mesmo uso, se sua rede e o Docker tiverem IPv6 | Direta (só IPv6 no Free, sem o add-on de IPv4) | `db.<REF>.supabase.co:5432` | `postgres` |
| Aplicação na Vercel (`DATABASE_URL`) | **Pooler, modo transação** | `<REGIAO_POOLER>.pooler.supabase.com:6543` | `postgres.<REF>` |

O modo transação não aceita prepared statements, pipelining nem estado de sessão (`SET`, `LISTEN`, tabelas temporárias) entre transações: o postgres.js usa `prepare: false`, como prevê o [plano](plano.md#5-restrições-do-ambiente-gratuito-e-como-lidar). Copie os hosts exatos do botão *Connect* do painel.

### 4.3 Migrações

Só no caminho B (ou depois do restore do caminho A, apenas para conferir):

```bash
cd web-app-nextjs
read -rs DB_PASSWORD   # senha do banco, digitada sem eco e fora do histórico
MIGRATION_DATABASE_URL="postgres://postgres.<REF>:${DB_PASSWORD}@<REGIAO_POOLER>.pooler.supabase.com:5432/postgres?sslmode=require" \
  npm run db:migrate
npm run db:migrate -- info   # com a mesma variável
unset DB_PASSWORD
```

`MIGRATION_DATABASE_URL` é uma URL `postgres://` (não JDBC), lida só pelo `scripts/db-migrate.mjs`; sem ela, o script usa `DATABASE_URL`, que no deploy é o pooler em modo transação, onde o Flyway não funciona. Se a senha tiver caracteres especiais (`@`, `:`, `/`, `%`), codifique-a para URL. O script converte a URL para JDBC, aceita só o parâmetro `sslmode` e passa usuário e senha ao contêiner `flyway/flyway:12.4.0` por variáveis de ambiente, nunca pela linha de comando; as migrações são as de `backend-api/src/main/resources/db/migration`, no schema `app`, e o histórico continua compatível com o Spring. Depois, `info` deve mostrar `V1` a `V14` aplicadas. Se o plano adotar RLS sem políticas nas tabelas de `app`, aplique e teste aqui.

### 4.4 Pausa e backups

- **Pausa:** o projeto Free é pausado quando não recebe atividade suficiente no banco durante uma semana; o dono recebe aviso por e-mail antes ([doc](https://supabase.com/docs/guides/platform/free-project-pausing)). O cron diário da Vercel (seção 5) gera atividade e deve evitar a pausa; se pausar, abra o projeto no painel e use **Resume project**. O prazo para restaurar está divergente nas fontes oficiais: 1 ano na [doc](https://supabase.com/docs/guides/platform/free-project-pausing) e 90 dias no [changelog de 2024](https://supabase.com/changelog/27497-paused-free-plan-projects-are-restorable-for-90-days); confira no painel.
- **Backups:** não há automáticos no Free, e o cron de backup da EC2 deixa de existir. Faça um dump manual periódico (por exemplo, semanal) pelo pooler em modo sessão:

  ```bash
  docker run --rm -it -v "$PWD:/b:z" postgres:18 pg_dump -n app --no-owner --no-privileges -Fc \
    -d "postgresql://postgres.<REF>@<REGIAO_POOLER>.pooler.supabase.com:5432/postgres" -f /b/pp-supabase-$(date +%F).dump
  ```

## 5. Provisionamento da Vercel (plano Hobby)

### 5.1 Projeto

1. Crie a conta Hobby e importe o repositório do GitHub **[autorização]**. Isso instala o app da Vercel no GitHub com acesso ao repositório **[autorização]**.
2. **Root Directory:** `web-app-nextjs`. Framework: Next.js (detectado). Branch de produção: `main`.
3. **Região das funções:** `gru1` (São Paulo, mesma região AWS `sa-east-1` do Supabase) em `vercel.json` (`"regions": ["gru1"]`) ou em *Settings → Functions*. O padrão é `iad1`, longe do banco; o Hobby permite uma só região ([doc](https://vercel.com/docs/functions/configuring-functions/region), [lista](https://vercel.com/docs/regions)).
4. Limites do Hobby que afetam o projeto ([plano Hobby](https://vercel.com/docs/plans/hobby), [limites de funções](https://vercel.com/docs/functions/limitations)): duração máxima de 300 s por função; corpo de requisição de até 4,5 MB e resposta de até 4,5 MB (sem streaming), o que vale para o ZIP da LGPD; 1 milhão de invocações e 4 h de CPU ativa por mês; logs de execução guardados por só 1 hora; *Instant Rollback* só para o deployment imediatamente anterior ([doc](https://vercel.com/docs/schedules/cron-jobs/manage-cron-jobs#rollbacks-and-promotions-with-cron-jobs)). Excedido um limite, a Vercel pode pausar a conta Hobby ([fair use](https://vercel.com/docs/limits/fair-use-guidelines)).

### 5.2 Variáveis de ambiente (Production)

Lista conferida com `src/server/env.ts` e o [README](../README.md#variáveis-de-ambiente). Marque as secretas como *Sensitive*. **A Vercel lê os valores no build:** mudar uma variável só vale depois de um novo deploy ([doc](https://vercel.com/docs/schedules/cron-jobs/manage-cron-jobs#which-cron_secret-value-vercel-sends)).

| Variável | Secreta | Valor |
|---|---|---|
| `DATABASE_URL` | sim | Pooler em modo transação (4.2), porta 6543. Host remoto usa TLS sempre: sem `sslmode`, o servidor acrescenta `sslmode=require`; `disable`, `allow` e `prefer` são recusados (veja o README) |
| `DATABASE_POOL_MAX` | não | `2` (padrão 5; cada instância de função abre o próprio pool, e o pooler do Free tem poucas conexões) |
| `SECURITY_JWT_SECRET` | sim | `openssl rand -base64 32` (32 bytes ou mais). Novo, diferente do da AWS; só invalida os access tokens, que duram 15 minutos. |
| `CRON_SECRET` | sim | `openssl rand -hex 32`. Só letras e números, porque vai num cabeçalho HTTP ([doc](https://vercel.com/docs/schedules/cron-jobs/manage-cron-jobs#securing-cron-jobs)). |
| `MAIL_HOST` | não | `smtp-relay.brevo.com` |
| `MAIL_PORT` | não | `587` |
| `MAIL_USERNAME` | não | Login SMTP do Brevo |
| `MAIL_PASSWORD` | sim | Chave SMTP do Brevo; gere uma nova para a Vercel e revogue a da AWS no desprovisionamento **[autorização]** |
| `MAIL_SMTP_AUTH` | não | `true` |
| `MAIL_SMTP_STARTTLS` | não | `true` (obrigatório com `MAIL_SMTP_AUTH=true`, salvo na porta 465) |
| `MAIL_FROM` | não | Remetente verificado no Brevo |
| `WEB_BASE_URL` | não | **Obrigatória na Vercel** (sem ela, o servidor recusa o ambiente) e com `https://`: `https://<DOMINIO>` ou o domínio de produção `*.vercel.app` (seção 6) |
| `SUBSCRIPTION_PERIOD` | não | `30d` (encurte só para testar o fim do premium) |
| `SYNC_TOMBSTONE_RETENTION` | não | Não defina: o padrão `P90D` é o do Spring |
| `DATA_EXPORT_RECOVERY_STALE_AFTER`, `DATA_EXPORT_RECOVERY_FAIL_AFTER` | não | Não defina: os padrões `10m` e `1h` são os do Spring |
| `SECURE_COOKIES` | não | Não defina: o padrão `true` é o exigido no deploy |

`MIGRATION_DATABASE_URL` não entra na Vercel: só o `db:migrate`, rodado do seu computador, a usa (4.3). `ADMIN_EMAILS` não existe no Next.js, porque a documentação OpenAPI não foi portada.

### 5.3 Crons

No `vercel.json` da pasta (a frequência é editável só ali e vale no próximo deploy):

```json
{
  "regions": ["gru1"],
  "crons": [
    { "path": "/api/cron/subscriptions", "schedule": "0 6 * * *" },
    { "path": "/api/cron/maintenance",   "schedule": "0 7 * * *" }
  ]
}
```

Fatos ([limites](https://vercel.com/docs/schedules/cron-jobs/usage-and-pricing), [gestão](https://vercel.com/docs/schedules/cron-jobs/manage-cron-jobs)):

- Hobby: **no mínimo uma vez por dia**; uma expressão mais frequente **falha o deploy**. O horário é em UTC e o disparo ocorre em qualquer minuto da hora marcada.
- A Vercel chama com `GET` e envia `Authorization: Bearer <CRON_SECRET>`. A rota compara em tempo constante e responde 401 sem o cabeçalho certo.
- Crons rodam só no deployment de produção, não seguem redirecionamentos (cuidado com `trailingSlash`) e não são repetidos se falharem; podem também ser perdidos ou duplicados, então as rotas precisam ser idempotentes (o `FOR UPDATE SKIP LOCKED` do plano atende).
- As rotas não precisam de configuração de cache: o projeto usa Cache Components (`cacheComponents: true`), com o qual `export const dynamic = 'force-dynamic'` não deve ser usado (o guia *Migrating to Cache Components* do Next.js manda removê-lo), e todo route handler passa por `apiRoute()`, que chama `connection()` (nunca é pré-renderizado) e responde com `Cache-Control: no-cache, no-store, max-age=0, must-revalidate`.
- A Vercel marca Cron Jobs como recurso *legacy*, a ser migrado para *Schedules*. Por ora funciona; fica como risco (seção 9).

### 5.4 E-mail pelo Brevo

O plano Free do Brevo permite 300 envios por dia e acrescenta a marca "Sent with Brevo" ([FAQ](https://help.brevo.com/hc/en-us/articles/208580669)). Para a fase de testes basta.

- Sem domínio próprio: mantenha o remetente verificado de hoje.
- Com domínio: em *Senders, Domains & Dedicated IPs → Domains*, autentique o domínio publicando no DNS os registros que o painel mostrar: código Brevo (TXT), DKIM (TXT ou dois CNAME) e DMARC (TXT) **[autorização]** ([guia](https://help.brevo.com/hc/en-us/articles/12163873383186)). O guia atual não pede SPF; se o painel pedir, inclua. Se já existir um registro DMARC no domínio, não crie um segundo.

## 6. Domínio

O `SITE_ADDRESS` atual está no `deploy/.env`, que não foi lido. Há dois casos; diga qual é o seu (seção 9).

### 6.1 Domínio próprio (registro A para o Elastic IP hoje)

1. **48 h antes da virada**, baixe o TTL do registro atual para 300 s no seu provedor de DNS **[autorização]**, para a troca e a volta atrás propagarem rápido.
2. Em *Settings → Domains* do projeto Vercel, **Add Existing** com `<DOMINIO>` **[autorização]**. Copie **os valores que o painel mostrar para este projeto** ([doc](https://vercel.com/docs/domains/working-with-domains/add-a-domain)):
   - domínio raiz (`exemplo.com.br`): registro **A**;
   - subdomínio (`app.exemplo.com.br`): registro **CNAME**, com um valor único por projeto;
   - se o domínio já estiver em outra conta Vercel: um **TXT** em `_vercel` para verificação.
   Não use IPs ou valores de memória nem de outro projeto. Para domínio raiz, a Vercel sugere acrescentar `www` e redirecionar entre os dois.
3. Na virada (7.5), **substitua** o registro A que aponta para o Elastic IP pelo registro indicado pela Vercel **[autorização]**. Não deixe os dois: registros A, AAAA ou CNAME conflitantes invalidam a configuração.
4. A Vercel emite e renova o HTTPS sozinha quando o domínio fica válido. O Caddy da EC2 deixa de renovar o certificado, o que não importa depois da troca.
5. `WEB_BASE_URL=https://<DOMINIO>` e **novo deploy** (as variáveis entram no build). Os links dos e-mails passam a usar o domínio.
6. Depois de uns dias estável, volte o TTL ao valor anterior.

### 6.2 Sem domínio próprio (sslip.io)

O `sslip.io` só resolve para o IP embutido no nome, então não serve para a Vercel. O endereço passa a ser o domínio de produção `<projeto>.vercel.app`: `WEB_BASE_URL=https://<projeto>.vercel.app` e novo deploy. Links em e-mails já enviados (confirmação, nova senha) apontam para o endereço antigo e deixam de funcionar quando a EC2 sair; os códigos valem 30 minutos, então o efeito é pequeno. Avise os testadores do endereço novo.

## 7. Ordem de virada e volta atrás

Cada passo só começa com o anterior conferido.

1. **Pré-requisitos:** F0 a F5 mescladas em `main`; a coleção Bruno passando contra o Next.js local (paridade, [plano](plano.md#61-f7-planejamento-da-migração-aws--vercel--supabase)); `npm audit` sem pendências altas.
2. **Supabase** (4.1 a 4.3). *Checkpoint:* `info` do Flyway com `V1` a `V14`.
3. **Vercel sem domínio** (5.1 a 5.3), com `WEB_BASE_URL` provisório no domínio `*.vercel.app` de produção. *Checkpoint:* deploy verde, região `gru1` no resumo do deployment.
4. **Testes de fumaça na URL de produção `*.vercel.app`** (não na URL de preview, que a *Deployment Protection* do Hobby pode bloquear, [plano Hobby](https://vercel.com/docs/plans/hobby)):
   - Saúde: `GET /actuator/health` (o mesmo caminho do Spring, usado por `requests/Health.bru`) responde `{"status":"UP"}` quando o banco responde e `503` com `{"status":"DOWN"}` quando não.
   - Bruno: crie `requests/environments/Vercel.bru` como o `Next.js.bru`, com `baseUrl: https://<projeto>.vercel.app` (sem tokens versionados), e rode a coleção como descrito em [requests/README.md](../../requests/README.md): cadastro com aceite dos termos, e-mail recebido pelo Brevo, confirmação, login, refresh pelo cookie, hábitos, registros, assinatura simulada, exportação LGPD e exclusão da conta de teste.
   - Cron: chame `/api/cron/subscriptions` sem cabeçalho (espera 401) e com `Authorization: Bearer` (espera 2xx); no dia seguinte, confira em *Observability → Schedules → Cron Jobs → View Logs* a primeira execução agendada. Os logs do Hobby duram 1 hora: olhe logo após o horário.
5. **Janela de virada** (avise os testadores):
   1. Caminho A: pare a API da EC2 e faça o dump final (2.A.2 a 2.A.4); restaure (2.A.5 a 2.A.7). Para isso, o projeto Supabase precisa estar vazio: se já rodou testes no passo 4, apague o schema pelo pooler em modo sessão, `docker run --rm -it postgres:18 psql "postgresql://postgres.<REF>@<REGIAO_POOLER>.pooler.supabase.com:5432/postgres" -c 'drop schema app cascade'` **[autorização]**. Recriar o projeto também serve, mas muda `<REF>`, o `DATABASE_URL` e exige novo deploy.
   2. Troque o DNS (6.1.3) ou adote o `*.vercel.app` (6.2).
   3. Ajuste `WEB_BASE_URL` e faça novo deploy.
   4. *Checkpoint:* `dig +short <DOMINIO>` mostra o valor da Vercel; HTTPS válido; login com uma conta migrada (os hashes BCrypt do Spring valem no Next.js); e-mail de recuperação com link no domínio novo.
6. **Observação por 7 dias**, com a EC2 parada (seção 3).
7. **Desprovisionamento** (seção 3, passos 4 a 8) e **documentação** (seção 8).

**Volta atrás** (até o fim da janela de 7 dias):

1. Se houve escritas na Vercel que importam, congele-as: ative a *Vercel Authentication* também para produção em *Settings → Deployment Protection* (disponível no Hobby, [plano Hobby](https://vercel.com/docs/plans/hobby)) **[autorização]**, e faça o dump do Supabase (4.4). Sem isso, os dados criados na Vercel se perdem na volta.
2. Ligue a instância **[autorização]** (o Elastic IP é o mesmo, desde que não tenha sido liberado) e suba só o banco: `sudo docker compose up -d database`.
3. Se houver dump do passo 1: `sudo docker compose exec -T database psql -U pequenos_passos -d pequenos_passos -c 'drop schema app cascade'` e `sudo docker compose exec -T database pg_restore -U pequenos_passos -d pequenos_passos --no-owner --no-privileges < pp-supabase-AAAA-MM-DD.dump` **[autorização]**.
4. Suba o resto: `sudo docker compose up -d` **[autorização]**, e confira nos logs da API a linha `Started PequenosPassosApiApplication` antes de mexer no DNS (o Caddy só atende pelo `SITE_ADDRESS`).
5. Volte o registro DNS para o A do Elastic IP **[autorização]**; com o TTL baixo, a troca leva minutos. O Caddy renova o certificado sozinho.
6. Desative os crons da Vercel (*Disable Cron Jobs*) **[autorização]**, para o Spring e o Next.js não processarem assinaturas em bancos diferentes ao mesmo tempo (decisão D3 do plano).

Para um erro só do código novo, o *Instant Rollback* da Vercel volta ao deployment anterior (no Hobby, só ao imediatamente anterior).

Depois de excluída a pilha, não há volta para a AWS: o Elastic IP liberado não se recupera e o disco foi apagado. Restaria recriar a pilha, rodar o `setup-aws.sh` e restaurar um dump.

## 8. Documentação a atualizar depois da execução

- [deploy/README.md](../../deploy/README.md): uma nota no início dizendo que o ambiente de testes publicado passou a ser Vercel + Supabase, com link para o README de `web-app-nextjs/`; o guia da AWS continua como alternativa do Spring (decisão D3).
- `web-app-nextjs/README.md`: o passo a passo do deploy (seções 4 a 6 resumidas), as agendas do `vercel.json`, a pausa do Supabase e o backup manual.
- [AGENTS.md](../../AGENTS.md) raiz: na linha de `deploy/`, apontar também o deploy na Vercel; na tabela de estrutura, a linha de `web-app-nextjs/` (criada na F0) mencionando a Vercel.
- [requests/README.md](../../requests/README.md): o ambiente `Vercel`.
- Este documento: registre o resultado do inventário (1.2), as datas da virada e da exclusão, e mude a situação para "executado".

## 9. Riscos e pontos abertos

**Perguntas para você:**

1. O `SITE_ADDRESS` atual é um domínio próprio ou `sslip.io`? Se for domínio, onde está o DNS (registrador, Cloudflare, Route 53)?
2. Os dados de teste da AWS devem ser mantidos (caminho A) ou descartados (caminho B)?
3. A janela de volta atrás de 7 dias com a instância parada está boa?
4. Usar o SES ou só o Brevo? Se o SES foi usado, as identidades e o usuário IAM de SMTP entram no desprovisionamento.

**Riscos:**

- **Inventário parcial:** a credencial da AWS estava expirada; pode haver recursos fora do template.
- **Termos do Hobby:** a Vercel restringe o Hobby a uso pessoal e não comercial, segundo os termos de serviço. **Não verifiquei o texto atual** ([termos](https://vercel.com/legal/terms)). Para testes com poucas pessoas e sem cobrança, deve servir; antes de abrir ao público ou cobrar, o plano muda.
- **Pausa do Supabase:** se o cron falhar por mais de uma semana, o banco pausa e o site fica fora até o *Resume project*.
- **Sem backups automáticos no Supabase Free:** depende do dump manual (4.4).
- **Cron Jobs legados:** a Vercel vai migrá-los para *Schedules*; o `vercel.json` pode precisar mudar.
- **Precisão do cron:** no Hobby, a execução é diária e em qualquer minuto da hora marcada; uma assinatura vencida pode levar até um dia para mudar de plano (aceito no [plano](plano.md#5-restrições-do-ambiente-gratuito-e-como-lidar)).
- **Limites de tamanho:** respostas de função até 4,5 MB; uma exportação LGPD maior que isso falharia, a não ser com streaming. Para o volume de testes, improvável.
- **Banco de 500 MB:** os ZIPs da LGPD ficam em `bytea`; a limpeza de exportações expiradas (cron de manutenção) precisa funcionar.
- **Sessões:** no caminho B, ou com troca de domínio para `*.vercel.app`, todos precisam entrar de novo. No caminho A com o mesmo domínio, os cookies de refresh continuam válidos, porque o Next.js guarda o mesmo hash (SHA-256 em hexadecimal) em `app.refresh_token`; vale conferir no teste de fumaça.
- **Limitação de requisições:** continua fora do escopo, como no [plano](plano.md#5-restrições-do-ambiente-gratuito-e-como-lidar); o WAF do Hobby permite até 3 regras próprias ([plano Hobby](https://vercel.com/docs/plans/hobby)), se for preciso.
- **Versão do PostgreSQL:** dump do 18 para o Supabase (provavelmente 17), não verificado no serviço hospedado. As migrações Flyway e os testes de integração do Next.js passam no PostgreSQL 17 (`TEST_POSTGRES_IMAGE=postgres:17`).
- **Pooler em modo transação:** os bloqueios de linha (`FOR UPDATE`, `SKIP LOCKED`) e o `REPEATABLE READ` só foram testados em PostgreSQL direto. No teste de fumaça após o deploy, crie hábitos em paralelo numa conta gratuita contra a URL publicada e confirme que só um é aceito (os demais recebem `409` `PLAN_LIMIT_ACTIVE_HABITS`).
