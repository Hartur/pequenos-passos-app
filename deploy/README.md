# Ambiente de testes na Oracle Cloud (grátis)

Este guia coloca a API, a web e o PostgreSQL numa única máquina ARM do plano **Always Free** da Oracle Cloud. Os e-mails saem pelo plano grátis do **Brevo** ou, se você tiver um domínio próprio, pelo **OCI Email Delivery**, da própria Oracle. Serve para testes com poucas pessoas, não para produção: não há alta disponibilidade, e o backup é só o descrito abaixo.

## Forma rápida: o assistente

[setup-oracle.sh](setup-oracle.sh) faz o caminho abaixo com você. Ele abre cada página da Oracle e do serviço de e-mail escolhido, diz o que clicar e guarda o que você copiar em `deploy/.env`, gerando as senhas sozinho. A parte do servidor ele faz por SSH: firewall, Docker, envio do último commit, subida da aplicação e backup diário. Rode na raiz do repositório, no seu computador:

```bash
bash deploy/setup-oracle.sh
```

Depois de novos commits, para enviar a versão nova e reiniciar:

```bash
bash deploy/setup-oracle.sh atualizar
```

O assistente envia só o que está commitado e lembra as respostas anteriores, então pode ser interrompido e rodado de novo. As seções abaixo descrevem os mesmos passos para quem preferir fazer à mão.

## Como funciona

| Serviço | Imagem | Papel |
|---|---|---|
| `web` | [web-app/Dockerfile](../web-app/Dockerfile) (Caddy) | Entrega o Angular, encaminha `/api/*` para a API e cuida do HTTPS |
| `api` | [backend-api/Dockerfile](../backend-api/Dockerfile) | API Spring Boot, acessível só pela rede interna |
| `database` | `postgres:18` | Banco com volume persistente, sem porta exposta |

A web e a API ficam na **mesma origem** porque o cookie de renovação de sessão usa `SameSite=Strict`. Só `/api/*` chega à API: `/actuator` não fica exposto. A documentação OpenAPI fica pública em `/api/v1/docs`.

## 1. Criar a conta e a máquina

1. Crie a conta em [oracle.com/cloud/free](https://www.oracle.com/cloud/free/). É preciso cartão para verificação. Escolha **Brazil East (São Paulo)** como região principal: os recursos grátis só existem nela, e ela não muda depois.
2. Em **Compute → Instances → Create instance**:
   - **Image:** Canonical Ubuntu 24.04.
   - **Shape:** Ampere `VM.Standard.A1.Flex`, com **2 OCPUs e 12 GB**. Isso cabe no limite grátis mesmo com a redução noticiada em 2026; confira o limite atual em *Governance → Limits*.
   - **SSH keys:** envie sua chave pública.
   - Se aparecer *Out of host capacity*, a Oracle está sem máquinas ARM livres. São Paulo tem um único *availability domain*, então trocar de domínio não resolve: veja [Quando falta capacidade](#quando-falta-capacidade).
3. Anote o **IP público** da máquina.

### Quando falta capacidade

A capacidade abre e fecha ao longo do dia. Para não ter de clicar em **Create** de novo a cada vez, salve a configuração e deixe um script tentando sozinho.

1. Na tela de criação da máquina, já preenchida, clique em **Save as stack**. A configuração fica no **Resource Manager** (Developer Services → Resource Manager → Stacks). Para tentar à mão, abra a stack e clique em **Apply**.
2. Instale o OCI CLI pelo [guia oficial](https://docs.oracle.com/iaas/Content/API/SDKDocs/cliinstall.htm). Uma forma simples é com `pipx`:

   ```bash
   pipx install oci-cli
   ```

3. Crie a chave de API: no console, menu do perfil → **User settings** → **Tokens and keys** (ou **API keys**) → **Add API key** → **Generate API key pair**. Baixe a chave privada para `~/.oci/oci_api_key.pem`, clique em **Add** e copie o trecho de configuração exibido para `~/.oci/config`, ajustando `key_file=~/.oci/oci_api_key.pem`. Proteja a chave e teste:

   ```bash
   chmod 600 ~/.oci/oci_api_key.pem ~/.oci/config && oci iam region list
   ```

   A chave dá acesso à sua conta: ela fica só no seu computador e nunca vai para o repositório.
4. Copie o **OCID** da stack, na página dela, e rode o script de tentativas a partir da raiz do repositório:

   ```bash
   bash deploy/retry-oracle-instance.sh OCID_DA_STACK
   ```

[retry-oracle-instance.sh](retry-oracle-instance.sh) aplica a stack, espera o resultado e, se faltar capacidade, tenta de novo a cada 5 minutos (`INTERVAL=600` antes do comando muda o intervalo). Quando a máquina é criada, ele mostra o IP público e para. Qualquer outro erro, como falha de autenticação ou limite da conta, também o faz parar, com a mensagem. Deixe-o rodando num terminal; Ctrl-C interrompe.

## 2. Abrir as portas 80 e 443

São dois bloqueios, e os dois precisam ser liberados:

1. **Na Oracle:** em *Networking → Virtual cloud networks → (sua VCN) → Security Lists → Default*, adicione regras de entrada `0.0.0.0/0`, TCP, portas `80` e `443`.
2. **Na máquina:** a imagem Ubuntu da Oracle vem com regras de `iptables` que bloqueiam tudo além do SSH. Acesse por SSH (`ssh ubuntu@IP`) e rode:

```bash
sudo iptables -I INPUT 6 -m state --state NEW -p tcp -m multiport --dports 80,443 -j ACCEPT
```

```bash
sudo netfilter-persistent save
```

## 3. Instalar o Docker

Siga [a instalação oficial para Ubuntu](https://docs.docker.com/engine/install/ubuntu/) (Docker Engine e plugin Compose). Depois, para usar o Docker sem `sudo`:

```bash
sudo usermod -aG docker ubuntu
```

Saia e entre de novo no SSH para valer.

## 4. Configurar o e-mail

A API envia por SMTP, então basta escolher um dos serviços abaixo e preencher as variáveis `MAIL_*`. Os limites grátis mudam com o tempo; confira-os no site de cada serviço.

| | Brevo | OCI Email Delivery |
|---|---|---|
| Limite grátis | 300 e-mails por dia | cerca de 100 por dia (3.000 por mês) |
| Remetente | Qualquer endereço verificado | Só de domínio próprio: a Oracle não aceita domínios como `gmail.com` |
| Conta | Separada | A mesma da Oracle Cloud |

Sem domínio próprio, use o Brevo. Com um remetente de provedor público, os e-mails ainda podem cair no spam; um domínio próprio com SPF e DKIM melhora a entrega nos dois serviços.

### Brevo

1. Crie a conta em [brevo.com](https://www.brevo.com/).
2. Em *Senders, Domains & Dedicated IPs*, cadastre e verifique o endereço que vai em `MAIL_FROM`.
3. Em *SMTP & API → SMTP*, gere uma chave SMTP. O *login* exibido vai em `MAIL_USERNAME`, e a chave em `MAIL_PASSWORD`.
4. `MAIL_HOST` é `smtp-relay.brevo.com`.

### OCI Email Delivery

1. No console da Oracle, abra *Developer Services → Email Delivery*, na região São Paulo.
2. Em *Email Domains*, crie o domínio de envio (por exemplo, `exemplo.com.br`). Nele, adicione o DKIM e crie no DNS o registro CNAME exibido. Acrescente também o SPF indicado pela Oracle.
3. Em *Approved Senders*, cadastre o endereço que vai em `MAIL_FROM` (por exemplo, `nao-responda@exemplo.com.br`).
4. No menu do perfil, abra *My profile → SMTP credentials* e gere uma credencial. O *username*, longo e com o OCID, vai em `MAIL_USERNAME`, e a senha, que só aparece uma vez, em `MAIL_PASSWORD`.
5. `MAIL_HOST` é `smtp.email.sa-saopaulo-1.oci.oraclecloud.com`. O endereço muda com a região: o remetente aprovado só vale na região em que foi criado.

Um remetente recém-criado pode levar alguns minutos para funcionar. Nos dois serviços, `MAIL_PORT` é `587`.

## 5. Subir a aplicação

Na máquina, clone o repositório e entre nesta pasta:

```bash
cd pequenos-passos-app/deploy && cp .env.example .env
```

Preencha o `.env`:

- `SITE_ADDRESS`: sem domínio próprio, use o IP com traços e o sufixo `sslip.io`. Por exemplo, o IP `203.0.113.10` vira `203-0-113-10.sslip.io`. O Caddy emite o certificado HTTPS sozinho.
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

Os arquivos ficam na mesma máquina; copie-os para fora se os dados de teste importarem.

## Cuidados

- **Máquina ociosa:** a Oracle pode recuperar instâncias Always Free com uso muito baixo por vários dias. Converter a conta para *Pay As You Go* evita isso e mantém grátis o que está dentro dos limites, mas qualquer recurso fora deles passa a ser cobrado. Confira as regras atuais na documentação da Oracle antes de decidir.
- **Segredos:** o `.env` fica só na máquina e está no `.gitignore`. Nunca o envie ao repositório.
- **Pagamento:** o compose fixa `PAYMENT_PROVIDER=simulated`; nenhuma cobrança é feita.
- **Fim do premium:** para testá-lo sem esperar 30 dias, encurte `SUBSCRIPTION_PERIOD` no `.env` (por exemplo, `2h`) e rode `docker compose up -d`.
