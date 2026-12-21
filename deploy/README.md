# Ambiente de testes na AWS

Este guia coloca a API, a web e o PostgreSQL numa única máquina **Amazon EC2**, na região **US East (N. Virginia)**, `us-east-1`. Os e-mails saem pelo plano grátis do **Brevo** ou, se você tiver um domínio próprio, pelo **Amazon SES**, da própria AWS. Serve para testes com poucas pessoas, não para produção: não há alta disponibilidade, e o backup é só o descrito abaixo.

Escolhemos `us-east-1` porque é a região mais barata para testes (a máquina e o disco custam cerca de um terço menos que em São Paulo). A região de produção ainda não está definida e será decidida depois; os dados de teste não devem ser migrados para lá. Se preferir outra região, use-a em todos os passos, inclusive no SES.

## Forma rápida: o assistente

Primeiro crie a máquina com a [pilha CloudFormation](#alternativa-criar-a-máquina-com-cloudformation) e prepare o remetente no [Brevo](#brevo). Depois, com o AWS CLI autenticado (`aws login --region us-east-1`), rode na raiz do repositório, no seu computador:

```bash
bash deploy/setup-aws.sh
```

O [assistente](setup-aws.sh) lê o Elastic IP da pilha `pequenos-passos-teste`, monta o `deploy/.env` (inclusive as senhas) e pede só a **chave SMTP**. O login SMTP, que não é segredo, é pedido apenas enquanto não estiver no `.env`. Em seguida, por SSH e sem pausas, cria a memória de troca, instala o Docker, envia o último commit, sobe a aplicação e agenda o backup diário.

Valores já gravados no `deploy/.env` são mantidos. Para usar um domínio próprio, outro remetente ou o Amazon SES, edite `SITE_ADDRESS` ou `MAIL_*` nesse arquivo. A região e o nome da pilha podem ser trocados com `AWS_REGION` e `STACK_NAME`.

Depois de novos commits, para enviar a versão nova e reiniciar:

```bash
bash deploy/setup-aws.sh atualizar
```

O assistente envia só o que está commitado e pode ser interrompido e rodado de novo. As seções abaixo descrevem os mesmos passos para quem preferir fazer à mão.

## Como funciona

| Serviço | Imagem | Papel |
|---|---|---|
| `web` | [web-app/Dockerfile](../web-app/Dockerfile) (Caddy) | Entrega o Angular, encaminha `/api/*` para a API e cuida do HTTPS |
| `api` | [backend-api/Dockerfile](../backend-api/Dockerfile) | API Spring Boot, acessível só pela rede interna |
| `database` | `postgres:18` | Banco com volume persistente, sem porta exposta |

A web e a API ficam na **mesma origem** porque o cookie de renovação de sessão usa `SameSite=Strict`. Só `/api/*` chega à API: `/actuator` não fica exposto. A documentação OpenAPI fica em `/api/v1/docs` e só abre para administradores: o navegador pede o e-mail e a senha de uma conta cujo e-mail esteja em `ADMIN_EMAILS`, no `.env`, e já tenha sido confirmado. Com `ADMIN_EMAILS` vazio, ninguém a vê. Depois de mudar o valor, rode `bash deploy/setup-aws.sh atualizar`.

## Custos

A AWS não tem uma máquina grátis por tempo indeterminado. Contas novas recebem créditos e um plano grátis com prazo; as regras mudaram em julho de 2025 e dependem de quando a conta foi criada. Confira os valores atuais em [aws.amazon.com/free](https://aws.amazon.com/free/) e os preços em [aws.amazon.com/ec2/pricing](https://aws.amazon.com/ec2/pricing/on-demand/). O que entra na conta:

- a máquina, por hora ligada;
- o disco, mesmo com a máquina desligada;
- o IPv4 público, inclusive o Elastic IP, cobrado por hora; um Elastic IP sem máquina associada continua cobrado;
- o envio de e-mails pelo SES, se for o escolhido.

Antes de criar qualquer coisa, crie um alerta de gastos em *Billing and Cost Management → Budgets → Create budget* (o modelo *Monthly cost budget* basta).

## Alternativa: criar a máquina com CloudFormation

[aws-stack.yaml](aws-stack.yaml) cria de uma vez o que os passos 1 e 2 fazem pelo console: key pair, security group, máquina e Elastic IP (e o budget, se `BudgetEmail` for informado). A máquina usa créditos de CPU no modo `standard`, sem cobrança extra, o que deixa a primeira compilação mais lenta. Com o AWS CLI autenticado, na raiz do repositório:

```bash
aws cloudformation deploy --region us-east-1 --stack-name pequenos-passos-teste --template-file deploy/aws-stack.yaml --parameter-overrides SshPublicKey="$(cut -d' ' -f1,2 ~/.ssh/id_ed25519.pub)" SshCidr="$(curl -s https://checkip.amazonaws.com)/32"
```

Depois rode o [assistente](#forma-rápida-o-assistente), que lê o Elastic IP da saída `ElasticIp` da pilha. Apagar a pilha apaga a máquina, **com o banco de dados**, e libera o IP.

## 1. Criar a conta e a máquina

1. Crie a conta em [aws.amazon.com](https://aws.amazon.com/). É preciso cartão. Depois de entrar, troque a região, no canto superior direito do console, para **US East (N. Virginia) us-east-1**.
2. Em **EC2 → Network & Security → Key Pairs → Actions → Import key pair**, importe sua chave pública SSH (por exemplo, `~/.ssh/id_ed25519.pub`) com o nome `pequenos-passos`.
3. Em **EC2 → Instances → Launch instances**:
   - **Name:** `pequenos-passos`.
   - **AMI:** Ubuntu Server 24.04 LTS. A arquitetura acompanha o tipo escolhido abaixo.
   - **Instance type:** `t4g.small` (ARM, 2 GB), a opção mais barata com memória suficiente. A máquina compila as imagens Docker e roda a JVM e o PostgreSQL ao mesmo tempo: com 1 GB, como nos tipos `micro`, a compilação costuma ficar sem memória. As imagens usadas funcionam em ARM.
   - **Key pair:** `pequenos-passos`.
   - **Network settings → Edit:** crie um *security group* `pequenos-passos` com as regras de entrada do [passo 2](#2-liberar-as-portas-no-security-group).
   - **Configure storage:** 30 GiB, `gp3`. Os 8 GiB padrão se esgotam com as camadas das imagens.
4. Clique em **Launch instance** e espere o estado **Running**.

### Elastic IP

O IP público comum muda quando a máquina é parada e ligada de novo, o que quebra o endereço do site e o certificado HTTPS. Para fixá-lo, em **EC2 → Network & Security → Elastic IPs → Allocate Elastic IP address**, aloque um endereço e, em **Actions → Associate Elastic IP address**, associe-o à máquina. Anote esse IP.

Parar a máquina (*Stop*) a mantém, com o disco e o IP, e só deixa de cobrar as horas da máquina. Encerrá-la (*Terminate*) apaga o disco e os dados. Se encerrar, libere também o Elastic IP (*Actions → Release Elastic IP addresses*).

## 2. Liberar as portas no security group

Na AWS, o *security group* é o único firewall a ajustar: a imagem Ubuntu não bloqueia portas por dentro. Em **EC2 → Network & Security → Security Groups → pequenos-passos → Edit inbound rules**, deixe estas regras:

| Tipo | Protocolo | Porta | Origem |
|---|---|---|---|
| SSH | TCP | 22 | *My IP* |
| HTTP | TCP | 80 | `0.0.0.0/0` |
| HTTPS | TCP | 443 | `0.0.0.0/0` |
| Custom UDP | UDP | 443 | `0.0.0.0/0` (HTTP/3, opcional) |

Se o seu IP mudar e o SSH parar de responder, atualize a regra da porta 22.

## 3. Preparar a máquina

Acesse por SSH. Na imagem Ubuntu da AWS o usuário é `ubuntu`:

```bash
ssh ubuntu@ELASTIC_IP
```

Crie 2 GB de memória de troca, para a compilação das imagens não faltar memória:

```bash
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile
```

```bash
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
```

Instale o Docker pela [instalação oficial para Ubuntu](https://docs.docker.com/engine/install/ubuntu/) (Docker Engine e plugin Compose). Depois, para usar o Docker sem `sudo`:

```bash
sudo usermod -aG docker ubuntu
```

Saia e entre de novo no SSH para valer.

## 4. Configurar o e-mail

A API envia por SMTP, então basta escolher um dos serviços abaixo e preencher as variáveis `MAIL_*`. Os limites e preços mudam com o tempo; confira-os no site de cada serviço.

| | Brevo | Amazon SES |
|---|---|---|
| Custo | Plano grátis com limite diário | Pago por e-mail enviado, além do que os créditos da conta cobrirem |
| Remetente | Qualquer endereço verificado | Endereço ou domínio verificado; com domínio próprio, SPF e DKIM melhoram a entrega |
| Destinatários no início | Qualquer um | Só endereços verificados, até a AWS liberar o acesso de produção |
| Conta | Separada | A mesma da AWS |

Sem domínio próprio, use o Brevo. Com um remetente de provedor público, os e-mails ainda podem cair no spam; um domínio próprio com SPF e DKIM melhora a entrega nos dois serviços.

### Brevo

1. Crie a conta em [brevo.com](https://www.brevo.com/).
2. Em *Senders, Domains & Dedicated IPs*, cadastre e verifique o endereço que vai em `MAIL_FROM`.
3. Em *SMTP & API → SMTP*, gere uma chave SMTP. O *login* exibido vai em `MAIL_USERNAME`, e a chave em `MAIL_PASSWORD`.
4. `MAIL_HOST` é `smtp-relay.brevo.com`.

### Amazon SES

1. No console, abra **Amazon Simple Email Service**, na mesma região da máquina.
2. Em **Configuration → Identities → Create identity**, crie o domínio de envio (por exemplo, `exemplo.com.br`) e publique no DNS os registros CNAME de DKIM exibidos. Acrescente também um registro SPF que inclua `amazonses.com`. Sem domínio próprio, dá para verificar um único endereço de e-mail, mas a entrega piora.
3. **Saia do sandbox.** Toda conta nova começa no *sandbox* do SES: só envia para endereços verificados em *Identities*, então quem se cadastrar não recebe o e-mail de confirmação. Em **Account dashboard → Request production access**, descreva o uso (e-mails transacionais de confirmação e de nova senha para poucos testadores) e envie. O pedido vale só para a região em que foi feito e é analisado pela AWS. Até a aprovação, cadastre como identidade o e-mail de cada testador.
4. Em **SMTP settings → Create SMTP credentials**, gere a credencial. O *SMTP user name* vai em `MAIL_USERNAME`, e a *SMTP password*, que só aparece uma vez, em `MAIL_PASSWORD`. Ela é diferente das chaves de acesso da AWS; não use essas chaves no `.env`.
5. `MAIL_HOST` é `email-smtp.us-east-1.amazonaws.com`. Em outra região, troque `us-east-1` pela dela.

Um remetente recém-verificado pode levar alguns minutos para funcionar. Nos dois serviços, `MAIL_PORT` é `587`.

## 5. Subir a aplicação

Na máquina, clone o repositório e entre nesta pasta:

```bash
cd pequenos-passos-app/deploy && cp .env.example .env
```

Preencha o `.env`:

- `SITE_ADDRESS`: sem domínio próprio, use o Elastic IP com traços e o sufixo `sslip.io`. Por exemplo, o IP `203.0.113.10` vira `203-0-113-10.sslip.io`. Com domínio, aponte um registro A para o Elastic IP e use o domínio. O Caddy emite o certificado HTTPS sozinho.
- `POSTGRES_PASSWORD` e `SECURITY_JWT_SECRET`: gere cada um com `openssl rand -base64 32`.
- `MAIL_*`: os dados do serviço de e-mail escolhido no passo 4.

Suba tudo. A primeira compilação leva alguns minutos:

```bash
docker compose up -d --build
```

Acompanhe a API até aparecer `Started PequenosPassosApiApplication`:

```bash
docker compose logs -f api
```

Abra `https://SITE_ADDRESS` no navegador.

## Atualizar

```bash
git pull && docker compose up -d --build
```

As migrações Flyway rodam sozinhas quando a API inicia.

## Backup do banco

O volume do Postgres não tem cópia automática. Um dump manual:

```bash
docker compose exec -T database pg_dump -U pequenos_passos pequenos_passos | gzip > backup-$(date +%F).sql.gz
```

Para um dump diário às 3h, coloque esta linha no `crontab -e` do usuário `ubuntu`, ajustando o caminho:

```
0 3 * * * cd /home/ubuntu/pequenos-passos-app/deploy && docker compose exec -T database pg_dump -U pequenos_passos pequenos_passos | gzip > /home/ubuntu/backup-$(date +\%F).sql.gz
```

Os arquivos ficam no disco da máquina e somem se ela for encerrada; copie-os para fora se os dados de teste importarem. Um *snapshot* do volume, em **EC2 → Elastic Block Store → Volumes → Actions → Create snapshot**, também guarda tudo, com custo próprio de armazenamento.

## Cuidados

- **Custos:** a máquina, o disco e o IP público são cobrados enquanto existirem; veja [Custos](#custos). Ao terminar os testes, encerre a máquina e libere o Elastic IP.
- **Segredos:** o `.env` fica só na máquina e está no `.gitignore`. Nunca o envie ao repositório, e não coloque nele as chaves de acesso da sua conta AWS.
- **Pagamento:** o compose fixa `PAYMENT_PROVIDER=simulated`; nenhuma cobrança é feita.
- **Fim do premium:** para testá-lo sem esperar 30 dias, encurte `SUBSCRIPTION_PERIOD` no `.env` (por exemplo, `2h`) e rode `docker compose up -d`.
