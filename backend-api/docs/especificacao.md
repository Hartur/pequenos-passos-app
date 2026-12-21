# Pequenos Passos API — especificação técnica

Este documento define as decisões técnicas da API backend. As regras de negócio estão em [docs/](../../docs/), principalmente em [planos e limites](../../docs/produto/planos-e-limites.md) e [notificações e registro rápido](../../docs/produto/notificacoes-e-registro-rapido.md). A implementação começa na etapa 6 do [roadmap](../../docs/roadmap.md), junto com a aplicação web.

Itens marcados como *proposta* são decisões iniciais a confirmar na preparação técnica.

## 1. Objetivo

- Permitir que uma pessoa com conta acompanhe seus hábitos e registros pela aplicação web e, depois, também pelo aplicativo Android.
- Aplicar os limites de cada plano no servidor, protegendo o serviço contra uso abusivo.
- Gerenciar a assinatura premium, com pagamento simulado até a etapa de pagamentos reais.
- Entregar os dados da pessoa pela LGPD em CSV e, no premium, gerar e importar backups criptografados.
- Receber com segurança os dados registrados offline no Android, sem perda nem duplicação.

## 2. Tecnologias

| Item | Escolha | Motivo |
|---|---|---|
| Linguagem | Java, versão LTS atual no início da implementação | Já prevista na visão do produto; ecossistema maduro e conhecido pela equipe. |
| Framework | Spring Boot (Web MVC, Security, Data JPA, Validation, Actuator) | Cobre API REST, autenticação, persistência e saúde do serviço sem bibliotecas avulsas. |
| Banco de dados | PostgreSQL | Relacional, transacional e adequado a dados estruturados como hábitos e registros. |
| Migrações | Flyway | Esquema versionado e reproduzível em todos os ambientes. |
| Build | Maven | *Proposta.* Padrão do ecossistema Java; pode ser trocado por Gradle se a equipe preferir alinhar com o Android. |
| Contrato | OpenAPI gerado a partir do código (springdoc-openapi) | Referência única para os clientes web e Android. |
| Tarefas agendadas | Agendamento do próprio Spring | Renovação e expiração de assinaturas, remoção de hábitos arquivados e avisos por e-mail, sem infraestrutura extra. |
| Criptografia | APIs padrão do Java (JCA), AES-256-GCM | Backup criptografado sem bibliotecas adicionais. |
| Testes | JUnit 5 e Testcontainers com PostgreSQL | Regras de limite, concorrência e remoção precisam ser testadas contra o banco real. |
| Empacotamento | Imagem de contêiner | Independe do provedor de hospedagem, que ainda não foi escolhido. |

## 3. Arquitetura

Camadas, de fora para dentro:

1. **API:** controladores REST, validação de entrada e conversão para o formato de erro padrão.
2. **Aplicação:** casos de uso (criar hábito, registrar, assinar, cancelar, exportar, importar, sincronizar), transações e autorização por dono do dado.
3. **Domínio:** regras de negócio puras, como limites de plano, contagem de registros por dia, transições de plano e datas de remoção. Sem dependência de Spring ou do banco, para testes rápidos.
4. **Persistência e integrações:** repositórios JPA, migrações Flyway, envio de e-mail e o provedor de pagamento.

Toda consulta é filtrada pela conta autenticada. Nenhum endpoint aceita o identificador do dono como parâmetro.

## 4. Autenticação e conta

*Proposta.*

- Cadastro com e-mail e senha. Senhas armazenadas com hash forte (Argon2 ou BCrypt, via Spring Security).
- Confirmação de e-mail e recuperação de senha por e-mail via SMTP configurável.
- **Access token** de curta duração (JWT, cerca de 15 minutos) e **refresh token** rotativo de longa duração, guardado no banco apenas como hash e revogável.
- **Web:** o refresh token é entregue em cookie `HttpOnly`, `Secure`, `SameSite=Strict`; o access token fica apenas em memória.
- **Android:** os tokens são entregues no corpo da resposta e guardados conforme [modo com conta e sincronização](../../android-app/docs/arquitetura/modo-conta-e-sincronizacao.md).
- Logout revoga o refresh token. Troca de senha revoga todas as sessões.
- Exclusão de conta remove hábitos, registros, sessões, assinatura, arquivos de exportação pendentes e dados de perfil. O prazo de expiração de cópias de segurança do provedor deve ser informado na política de privacidade.
- Login com provedores externos (Google e outros) é evolução posterior.
- **Documentação OpenAPI** (`/api/v1/docs`, `/api/v1/swagger-ui/**`, `/api/v1/api-docs/**`): só para administradores, numa cadeia de segurança própria com HTTP Basic e sem sessão. Administradora é a conta cujo e-mail está em `ADMIN_EMAILS` e já foi confirmado; não há papéis no banco. Sem credenciais ou com senha errada, `401` com `WWW-Authenticate: Basic`; conta que não é administradora, `403`. O token Bearer não abre a documentação, e o HTTP Basic não abre o restante da API.

O cadastro exige o aceite dos Termos de Uso e da Política de Privacidade ([regra de produto](../../docs/produto/telas-e-interacoes.md#cadastro-e-confirmação-de-e-mail)): `POST /auth/register` recebe `acceptedTermsVersion`, que deve ser igual à versão vigente (constante `TermsOfUse.CURRENT_VERSION`); ausente, em branco ou diferente, a resposta é `400` com o código `TERMS_NOT_ACCEPTED`, sem criar a conta. A conta guarda a versão aceita e a data do aceite (`terms_version` e `terms_accepted_at`, nulos nas contas anteriores à regra), e a exportação de dados as inclui em `conta.csv`. Ao publicar uma nova versão dos termos, a constante muda junto na API, na web (`TERMS_VERSION`) e no Android (`TermsOfUse.VERSION`). O cadastro cria a conta sem confirmar o e-mail e envia um código para confirmação. A confirmação de e-mail e a recuperação de senha usam a mesma estratégia: código numérico de 5 dígitos (de `00000` a `99999`, com zeros à esquerda) gerado por fonte criptograficamente segura, de uso único, vinculado à conta, armazenado somente como hash e válido por 30 minutos. Como o código é curto, ele nunca identifica a conta sozinho: a validação recebe o e-mail e o código, considera apenas o código mais recente ainda não usado da conta e aceita no máximo 5 tentativas erradas; a quinta tentativa errada invalida o código, e é preciso solicitar outro. E-mail sem conta, código errado, expirado, já usado ou invalidado recebem a mesma resposta `400`, sem revelar qual caso ocorreu. Para que pedir novos códigos não renove as tentativas sem limite, cada conta recebe no máximo 5 códigos por hora e 10 por 24 horas em cada fluxo (confirmação de e-mail e recuperação de senha), contando o código enviado no cadastro; acima do limite, o pedido de envio responde da mesma forma, mas não gera nem envia código, e o código anterior continua válido. Além desses limites, `POST /auth/email-confirmations` e `POST /auth/password-resets` só geram um novo código depois do intervalo desde o anterior definido em [telas e interações](../../docs/produto/telas-e-interacoes.md); o intervalo é calculado pelas datas de criação dos tokens da conta, e a resposta não informa o tempo restante, para não revelar contas cadastradas. O e-mail inclui o código e um link para a web com `email` e `code` na query string; a tela também permite digitar o código. A confirmação (`POST /auth/email-confirmations/confirm` com `email` e `code`) invalida o código, e o login é recusado até a confirmação. `POST /auth/email-confirmations` com o e-mail reenvia a confirmação: para conta ainda não confirmada, gera novo código e invalida os anteriores não usados; a resposta é sempre `204`, exista ou não a conta, esteja ou não confirmada. O e-mail de confirmação só é enviado depois que a transação que grava o token é confirmada, e fora da thread da requisição, para que o tempo de resposta não dependa do envio; falha no envio não altera a resposta. A recuperação de senha usa `POST /auth/password-resets` para solicitar o envio do código e `POST /auth/password-resets/confirm`, com `email`, `code` e `newPassword`, para concluir a troca; a solicitação sempre retorna resposta genérica, exista ou não a conta, para não revelar contas cadastradas. Cada nova solicitação para uma conta invalida os códigos de redefinição anteriores não usados. O e-mail de redefinição é enviado depois que a transação é confirmada e fora da thread da requisição, para que o tempo de resposta não dependa do envio do e-mail; pelo mesmo motivo, o login com e-mail sem conta também executa uma verificação de senha com custo equivalente. Não registrar código, token, senha ou e-mail completo em logs. O serviço de envio de e-mail é configurado por ambiente; falhas não devem expor se existe conta. Na entrega inicial, as sessões usam `clientType=WEB` (padrão) ou `ANDROID`: ambos recebem access token no JSON; a web recebe o refresh token somente em cookie `HttpOnly`, `Secure`, `SameSite=Strict`, e o Android recebe o refresh token no corpo. Requisições web de refresh/logout enviam `X-Refresh-Request: true` e o cookie.

No contrato inicial de `/me`, os dados editáveis são nome de exibição e fuso horário. Foto e preferências ainda não têm formato/campos de produto definidos e ficam fora desta entrega; não armazenar URLs ou JSON arbitrário como substituto.

## 5. Recursos da API

Prefixo `/api/v1`. Formato JSON. Erros no formato *Problem Details* (RFC 9457), com um campo `code` estável para os clientes.

| Recurso | Operações | Etapa |
|---|---|---|
| `/auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout` | cadastro, autenticação, renovação e revogação de sessão | 7 |
| `/auth/email-confirmations`, `/auth/email-confirmations/confirm` | reenviar código de confirmação por e-mail; validar e-mail e código e confirmar o e-mail cadastrado | 7 |
| `/auth/password-resets`, `/auth/password-resets/confirm` | solicitar código de recuperação por e-mail; validar e-mail e código e definir nova senha | 7 |
| `/me`, `/me/password` | consultar/alterar nome e fuso horário; alterar senha; `DELETE /me` exclui a conta | 7 |
| `/me/plan` | plano atual, limites e uso atual: hábitos ativos; `dailyLogs`, total de registros do dia (fuso da conta) somando todos os hábitos não ocultados; e `dailyLogsByHabit` (`habitId`, `count`), registros do dia por hábito, que é o valor comparável a `limits.dailyLogsPerHabit` | 7 |
| `/me/subscription` | consultar; `POST` assina; `POST /cancel` cancela ao fim do período; `POST /resume` desfaz o cancelamento antes do fim | 7 |
| `/me/active-habit` | `GET` informa se a escolha está pendente e lista os candidatos; `POST` registra a escolha, aceita uma única vez por mudança de plano | 7 |
| `/me/data-requests` | `POST` solicita; `GET /{requestId}` consulta o andamento; `GET /{requestId}/download` baixa o arquivo | 7 |
| `/habits` | listar, criar, consultar, alterar, excluir | 7 |
| `/habits/{id}/archive` e `/unarchive` | arquivar e reativar, respeitando o limite de hábitos ativos | 7 |
| `/habits/{id}/logs` | listar por período | 7 |
| `/habits/{id}/logs/{logId}` | `PUT` cria ou atualiza o registro com identificador gerado pelo cliente; `DELETE` exclui. `version` opcional no corpo do `PUT` (ver [sincronização](#13-sincronização)) | 7 |
| `/reports/daily` | relatório simples por hábito/dia; o Premium pode retornar vários status no mesmo dia | 7 |
| `/sync/changes` | `GET` recebe as alterações desde um marcador, incluindo marcações de remoção; `POST` envia um lote de alterações com resultado por item ([contrato](#13-sincronização)) | 10 |
| `/backups` | `POST` gera um backup; `POST /import` importa um backup | 11 |

A origem de um registro (`source`) aceita `WEB`, `ANDROID` e `NOTIFICATION` (registro feito pela ação da notificação). É a origem da criação: corrigir o registro não a troca.

O `PUT` com identificador do cliente torna a gravação de registros idempotente: cliques repetidos, toques repetidos na notificação e reenvios da fila offline resultam no mesmo registro.

## 6. Aplicação dos limites

- Os valores de cada plano vêm de [planos e limites](../../docs/produto/planos-e-limites.md) e ficam em um único ponto do domínio, nunca espalhados pelos controladores.
- Criar hábito, reativar hábito, criar registro e importar backup verificam o limite dentro da mesma transação que grava o dado. A verificação bloqueia a linha da conta ou do hábito (`SELECT ... FOR UPDATE`) para que duas requisições simultâneas não ultrapassem o limite.
- Atualizar um registro existente não consome limite.
- A contagem diária usa a data local do registro informada pelo cliente, validada contra o fuso horário enviado (rejeitando datas futuras além de um dia de tolerância). O fuso enviado é aceito para atender quem viaja e a fila offline, mas o "hoje" usado na validação nunca passa da data atual em UTC+14, o fuso mais adiantado do planeta; deslocamentos aceitos pelo formato, como `+18:00`, não ampliam a tolerância.
- Recusas por limite retornam `409 Conflict` com `code` `PLAN_LIMIT_ACTIVE_HABITS` ou `PLAN_LIMIT_DAILY_LOGS` e os valores do limite, para que os clientes expliquem a situação sem culpa.

## 7. Assinatura e pagamento simulado

Até a etapa 13 do roadmap, todo pagamento é simulado e sempre aprovado.

- O domínio depende de uma interface única de provedor de pagamento (por exemplo, `PaymentGateway`). A implementação inicial, `SimulatedPaymentGateway`, aprova toda cobrança sem contatar nenhum serviço externo.
- O provedor ativo é escolhido por configuração. A troca pelo provedor real na etapa 13 não deve alterar as regras de plano, a assinatura nem as transições.
- A assinatura registra estado (ativa, cancelada ao fim do período, expirada), início e fim do período, renovação automática e o provedor usado (`simulated`).
- *Proposta:* período mensal. A duração é configurável, para que os testes possam simular expirações em minutos.
- Uma tarefa agendada processa os fins de período: renova as assinaturas não canceladas (com o provedor simulado, sempre com sucesso) e expira as canceladas, executando a mudança para o gratuito descrita abaixo. Cada assinatura é processada em uma transação própria; a falha de uma é registrada em log e não impede o processamento das demais, que voltam a ser tentadas na execução seguinte.
- As respostas de assinatura informam que o pagamento é simulado, para que os clientes mostrem esse aviso.
- Preços não estão definidos; o provedor simulado não registra valores cobrados.
- A duração do período é configurada por `SUBSCRIPTION_PERIOD` (padrão técnico de 30 dias; testes podem usar minutos). A renovação e a expiração são processadas por tarefa agendada.
- `GET /me/active-habit` lista somente hábitos que estavam ativos. Se não houver nenhum hábito ativo na expiração, a conta muda para gratuito sem ficar bloqueada numa escolha sem candidatos; hábitos arquivados ficam ocultos e seguem o prazo de remoção.

### Mudança para o gratuito

Conforme [planos e limites](../../docs/produto/planos-e-limites.md#cancelar-ou-deixar-expirar-o-premium).

**Na expiração da assinatura**, em uma única transação:

1. Muda o plano da conta para gratuito e marca a escolha do hábito como pendente.
2. Agenda a data de remoção (data da mudança mais 3 meses) para todos os hábitos da conta.
3. Registra a mudança na sequência de alterações, para que os clientes atualizem as telas.

**Enquanto a escolha estiver pendente**, as operações sobre hábitos e registros retornam `409 Conflict` com `code` `ACTIVE_HABIT_CHOICE_REQUIRED`. Continuam disponíveis autenticação, perfil, assinatura, solicitação de dados pela LGPD e exclusão de conta.

**Ao receber a escolha** (`POST /me/active-habit`), em uma única transação:

1. Mantém o hábito escolhido ativo e limpa sua data de remoção.
2. Marca todos os demais como ocultados (`hidden_reason = PLAN_DOWNGRADE`), mantendo a data de remoção já agendada.
3. Encerra a escolha pendente. Uma nova chamada retorna `409 Conflict` com `code` `ACTIVE_HABIT_ALREADY_CHOSEN`.

**Regras de ocultação:**

- Hábitos ocultados não aparecem em nenhum endpoint de leitura (listagem, relatórios, sincronização), exceto na solicitação de dados pela LGPD.
- Nenhuma operação permite reativar, desarquivar ou registrar em um hábito ocultado enquanto a conta estiver no gratuito. A recusa vale para qualquer cliente, não só para as interfaces oficiais.
- Ao assinar novamente antes da remoção, os hábitos ocultados passam a arquivados, voltam a aparecer e perdem a data de remoção.
- *Proposta:* se a escolha não for feita até a data de remoção, a tarefa de remoção mantém o hábito com o registro mais recente e remove os demais.
- Se houver empate ou todos os hábitos estiverem sem registro, a tarefa desempata por criação mais antiga e UUID.

## 8. Remoção de hábitos ocultados

- Uma tarefa agendada diária remove definitivamente os hábitos ocultados cuja data de remoção já passou, junto com seus registros e histórico de metas.
- A tarefa é idempotente e processa cada conta em uma transação própria, para não bloquear o banco; a falha em uma conta não impede a remoção nas demais.
- Os aparelhos Android já apagam a cópia local no momento da ocultação (ver seção 13); a remoção definitiva não exige nova sincronização.
- *Proposta:* outra tarefa diária envia os avisos por e-mail 30 e 7 dias antes da remoção, registrando o envio para não repetir avisos.
- Os avisos por e-mail ainda não são enviados: dependem da escolha de um serviço de e-mail, que permanece em aberto. A data de remoção é disponibilizada pela API para a interface informar a pessoa.
- Os logs da tarefa registram quantidades e identificadores técnicos, nunca nomes de hábitos ou observações.

## 9. Solicitação de dados pela LGPD (CSV)

- Disponível para qualquer conta, em qualquer plano.
- A geração é assíncrona: a solicitação é registrada, o arquivo é montado em segundo plano e a pessoa baixa pela aplicação quando estiver pronto.
- Antes de gerar, o processamento reserva a solicitação com bloqueio da linha (`FOR UPDATE SKIP LOCKED`) e só prossegue se ela ainda estiver pendente; assim, duas execuções nunca geram a mesma solicitação. Uma falha na geração marca a solicitação como `FAILED`.
- Se a fila de processamento estiver cheia, a solicitação continua pendente (a resposta segue `202 Accepted`). Uma tarefa agendada (`data-export.recovery-cron`, padrão a cada 5 minutos) gera de novo as solicitações pendentes há mais de `data-export.recovery.stale-after` (padrão 10 minutos), como as perdidas por reinício do servidor, e marca como `FAILED` as pendentes há mais de `data-export.recovery.fail-after` (padrão 1 hora).
- O formato é um arquivo ZIP com um CSV por tipo de dado (`conta.csv`, `assinaturas.csv`, `habitos.csv`, `metas.csv`, `registros.csv`), em UTF-8 com BOM e separador ponto e vírgula, para abrir corretamente em planilhas configuradas em português.
- O arquivo é armazenado como `BYTEA` na linha da solicitação, com acesso somente por conta autenticada; a exclusão da conta remove a linha pelo vínculo `ON DELETE CASCADE`.
- O download exige autenticação, expira em 7 dias e a tarefa diária remove a solicitação e o conteúdo armazenado depois disso.
- É permitida no máximo uma solicitação a cada 24 horas por conta, usando o bloqueio transacional da linha da conta para evitar duplicidade concorrente. Solicitações com estado `FAILED` não contam nesse limite, para que a pessoa possa tentar de novo.
- Textos digitados pela pessoa (nome, e-mail, nome e descrição do hábito, categoria, unidade, contexto e observação) que comecem por `=`, `+`, `-`, `@`, tabulação ou retorno de carro recebem um apóstrofo inicial para não serem interpretados como fórmula por planilhas. Valores gerados pelo sistema (identificadores, números, datas e estados) são exportados sem alteração. O conteúdo dos campos é sempre citado e aspas internas são escapadas.
- A coluna `dias_da_semana` de `habitos.csv` lista os dias com os números usados pela API, de 1 (segunda-feira) a 7 (domingo), separados por vírgula (por exemplo, `1,3,5`).
- O histórico de metas registra os valores configurados desde a implantação da tabela; a API não cria histórico retroativo que não tenha sido persistido.
- Nenhum endpoint importa CSV. O arquivo é somente para consulta.

## 10. Backup e importação (JSON criptografado)

Recurso premium da etapa 11.

### Formato do arquivo

```json
{
  "format": "pequenos-passos-backup",
  "formatVersion": 1,
  "createdAt": "2027-01-15T12:00:00Z",
  "keyId": "backup-key-2027-01",
  "algorithm": "AES-256-GCM",
  "nonce": "<base64>",
  "ciphertext": "<base64>"
}
```

- O conteúdo (`ciphertext`) é um JSON compactado com hábitos, histórico de metas e registros, com versão de esquema própria.
- A criptografia autenticada (AES-256-GCM) impede a leitura e detecta qualquer alteração no arquivo.
- Os campos `format`, `formatVersion`, `keyId` e o identificador da conta entram como dados associados autenticados. Assim, o backup só é aceito na conta que o gerou (*proposta* de [planos e limites](../../docs/produto/planos-e-limites.md#backup-e-importação-premium)).

### Chaves

- A chave de 256 bits fica no gerenciador de segredos do provedor de hospedagem, nunca no repositório, no banco ou nos logs.
- O `keyId` permite trocar a chave periodicamente; chaves antigas continuam disponíveis só para leitura dos backups já emitidos.
- Perder a chave torna todos os backups ilegíveis. A chave precisa de cópia de segurança e procedimento de recuperação documentados antes de liberar o recurso.

### Importação

1. Verifica se a conta é premium e se o arquivo não ultrapassa 5 MB.
2. Descriptografa e valida a autenticação; arquivos alterados, de outra conta ou com chave desconhecida retornam `422` com `code` `BACKUP_INVALID`.
3. Valida o esquema do conteúdo e os tamanhos de campo, como em qualquer gravação.
4. Em uma transação, cria hábitos e registros que não existam na conta, identificados pelos UUIDs; itens já existentes são mantidos como estão.
5. Aplica os limites do plano; se a importação ultrapassar um limite, nada é gravado e a resposta informa o limite.

## 11. Proteção contra abuso

*Valores iniciais de proposta, a calibrar com métricas.*

| Proteção | Valor inicial |
|---|---|
| Requisições autenticadas por conta | 120 por minuto |
| Tentativas de login por e-mail e por IP | 5 por minuto, com bloqueio progressivo |
| Cadastros por IP | 5 por hora |
| Tamanho do corpo da requisição | 64 KB (5 MB na importação de backup) |
| Nome do hábito | 80 caracteres |
| Descrição do hábito | 500 caracteres |
| Observação do registro | 1.000 caracteres |
| Itens por envio de sincronização | 200 |
| Solicitações de dados pela LGPD | 1 a cada 24 horas (solicitações que falharam não contam) |
| Geração de backups | *a definir na etapa 11* |
| Total de hábitos armazenados por conta | ponto aberto em [planos e limites](../../docs/produto/planos-e-limites.md) |

O limite de requisições pode ser implementado na própria aplicação (por exemplo, com Bucket4j) ou na infraestrutura de hospedagem. A escolha depende do provedor e deve ser justificada na preparação técnica.

## 12. Modelo de dados

Tabelas iniciais, derivadas das estruturas conceituais da [visão do produto](../../docs/product-spec.md#6-plataformas-e-dados-conceituais):

- **user_account:** id, e-mail, hash da senha, nome, foto, plano, escolha de hábito pendente, fuso horário, preferências, e-mail confirmado, datas de criação e atualização.
- **refresh_token:** id, conta, hash do token, expiração, revogação, aparelho ou navegador de origem.
- **subscription:** id, conta, estado, provedor, início e fim do período, cancelamento ao fim do período, datas de criação e atualização.
- **habit:** id (UUID do cliente), conta, nome, descrição, categoria, unidade, meta, frequência, dias da semana, contexto, início, arquivado em, ocultado em, motivo da ocultação, data de remoção agendada, versão, sequência de alterações, datas de criação e atualização.
- **habit_log:** id (UUID do cliente), hábito, conta, data local, status, quantidade, duração, observação, origem (notificação, Android, web, importação), horário da declaração, horário da atividade quando informado, versão, sequência de alterações, datas de criação e atualização. O horário da declaração é o momento em que o registro foi criado e não muda quando ele é corrigido; a correção altera somente a data de atualização. Os vários status de um dia no Premium seguem a ordem de declaração.
- **habit_goal_history:** hábito, meta, início e fim da vigência.
- **data_export_request:** id, conta, estado, arquivo ZIP, criação e expiração.
- **removal_notice:** hábito, tipo de aviso (30 ou 7 dias), data de envio.
- **sync_tombstone:** marcação de remoção para a sincronização: conta, tipo da entidade (hábito ou registro), identificador, motivo (excluído ou ocultado), versão, sequência de alterações e data de criação.

Em `user_account`, `change_seq` é o contador de alterações da conta (marcador de sincronização) e `sync_purged_through_seq` guarda o maior número de marcação já removida pela retenção. `habit.version` e `habit_log.version` começam em 1 e sobem a cada alteração aceita; `change_seq` de hábito e registro recebe o número da alteração.

As exclusões são físicas (não há `deleted_at`). Excluir ou ocultar grava uma marcação em `sync_tombstone`, mantida por 90 dias (configurável) para que os aparelhos sincronizem a remoção; depois, a marcação é removida. Datas e horários são gravados em UTC; a data local do registro é gravada como data sem horário.

## 13. Sincronização

Usada pelo aplicativo Android a partir da etapa 10; a web lê diretamente os recursos da API e não muda por causa dela. As regras de produto estão em [planos e limites](../../docs/produto/planos-e-limites.md#criar-conta-a-partir-do-modo-sem-conta); o comportamento do aparelho está em [modo com conta e sincronização](../../android-app/docs/arquitetura/modo-conta-e-sincronizacao.md). Decidido em 18/12 (D1), a revisar.

### Versão, sequência e marcações

- `version` de hábito e registro sobe 1 a cada alteração aceita, por qualquer endpoint.
- Cada alteração aceita recebe o próximo número da conta: `UPDATE app.user_account SET change_seq = change_seq + 1 ... RETURNING change_seq`, uma vez por linha alterada. O `UPDATE` trava a linha da conta, então os números saem na ordem de confirmação, inclusive nos caminhos que não travavam a conta (tarefa de expiração, escolha do hábito). Não usar uma `SEQUENCE` global, que permitiria ao aparelho pular alterações.
- Excluir um hábito grava uma marcação só do hábito (os registros dele ficam implícitos). Excluir um registro grava a marcação do registro. Ocultar (escolha após o fim do premium) grava uma marcação `HIDDEN` por hábito.
- Reassinar apaga as marcações `HIDDEN` e dá novo número ao hábito e a todos os registros dele, para que sejam reenviados. A remoção definitiva dos ocultados após 3 meses não gera marcação (o aparelho já apagou).
- Criar uma entidade com o identificador de uma marcação existente apaga a marcação (o identificador do registro rápido é determinístico por hábito e dia e pode voltar depois de desmarcar).
- **Retenção:** marcações com mais de 90 dias (`SYNC_TOMBSTONE_RETENTION`, padrão `P90D`) são removidas por tarefa diária, que atualiza `sync_purged_through_seq`.

### Endpoints atuais

Continuam iguais, com acréscimos compatíveis: as respostas de hábito e registro trazem `version`; `HabitRequest` e `LogRequest` aceitam `version` opcional (presente e diferente da atual: `409` `VERSION_CONFLICT` com `currentVersion`; ausente: sem conferência, como a web envia hoje). `LogRequest.source` aceita `NOTIFICATION`.

### Recebimento: `GET /sync/changes?cursor=&limit=`

- `cursor` ausente significa desde o início. `limit` padrão 200, máximo 500 (acima disso, `400`).
- O marcador é **opaco** para o cliente (hoje, o `change_seq` em texto). Se for anterior a `sync_purged_through_seq`, a resposta traz `resetRequired: true` e nenhuma alteração, e o cliente refaz a leitura sem marcador.
- Não é bloqueado por `ACTIVE_HABIT_CHOICE_REQUIRED`.
- Resposta `200`: `changes` (por `changeSeq` crescente, unindo hábitos, registros e marcações), `nextCursor`, `hasMore`, `resetRequired` e `account` (plano, limites, `activeHabitChoicePending`, `hiddenHabitCount`, `removalAt`).
- Cada alteração traz `type` (`HABIT` ou `HABIT_LOG`), `id`, `changeSeq`, `version`, `removed` e o estado atual completo (campos de `HabitResponse` ou `LogResponse`), não a diferença. Remoções trazem `removed: true` e `reason` (`DELETED` ou `HIDDEN`).
- Hábitos e registros ocultados não aparecem (só a marcação do hábito); registros de hábito excluído também não.

### Envio: `POST /sync/changes`

- Corpo `{ "items": [...] }` com 1 a 200 itens (acima disso, `400` `SYNC_BATCH_TOO_LARGE`), dentro do limite de corpo de 64 KB.
- Os itens são processados **na ordem enviada**, cada um na sua transação, com as mesmas regras de `HabitService` e `HabitLogService` (limites com a linha da conta travada, validações, data do registro). Ordem recomendada ao cliente: exclusões de registros, hábitos (criar, alterar, arquivar ou reativar), registros, exclusões de hábitos.
- Cada item tem `type`, `op` (`UPSERT` ou `DELETE`), `id`, `baseVersion` (ausente = criação) e `habit` ou `log` com os campos do recurso. O registro aceita `source` (inclui `NOTIFICATION`) e `declaredAt`.
- A resposta traz um resultado por item, na mesma ordem: `outcome` `APPLIED` (com `version` e `changeSeq`), `CONFLICT` (`VERSION_CONFLICT` e o estado atual em `current`), `REFUSED` (com `code` e, para limites, `limit`) ou `GONE` (`HABIT_REMOVED`, com `reason`). Um item recusado não desfaz os outros.

| Situação | Resultado |
|---|---|
| Id de hábito ocultado ou com marcação (qualquer `op`, verificado antes das linhas seguintes) | `GONE` com `reason` (`HIDDEN` ou `DELETED`); exceção: criação de id com marcação `DELETED` segue a linha seguinte. |
| `UPSERT` sem `baseVersion`, id inexistente | Cria (apagando a marcação de mesmo id, se houver). Hábito com `archivedAt` nasce arquivado sem conferir o limite de ativos; sem `archivedAt`, confere. `APPLIED`. |
| `UPSERT` sem `baseVersion`, id existe com **o mesmo conteúdo** | `APPLIED` com a versão atual (reenvio após resposta perdida). |
| `UPSERT` sem `baseVersion`, id existe com conteúdo diferente | `CONFLICT` `VERSION_CONFLICT` com `current`. |
| `UPSERT` ou `DELETE` com `baseVersion` igual à atual | Aplica; `version` + 1. Em hábito, mudar `archivedAt` segue as regras de arquivar e reativar (reativar confere o limite: `REFUSED` `PLAN_LIMIT_ACTIVE_HABITS`). |
| `UPSERT` ou `DELETE` com `baseVersion` diferente da atual | `APPLIED` se o conteúdo enviado já é o atual (idempotência); senão `CONFLICT` `VERSION_CONFLICT` com `current`. |
| `UPSERT` com `baseVersion` de entidade removida | `GONE` com `reason` pela marcação; sem marcação, `DELETED`. |
| `DELETE` de entidade inexistente | `APPLIED` (idempotente). |
| Registro de hábito inexistente, excluído ou ocultado | `GONE` `HABIT_REMOVED` com `reason`. |
| Registro novo em hábito arquivado | Aceito se `declaredAt` for anterior ou igual a `archivedAt`; senão `REFUSED` `HABIT_ARCHIVED`. |
| Limite diário ou de ativos | `REFUSED` com o `code` (`PLAN_LIMIT_DAILY_LOGS`, `PLAN_LIMIT_ACTIVE_HABITS`) e o `limit` atuais. |
| Escolha do hábito pendente | `REFUSED` `ACTIVE_HABIT_CHOICE_REQUIRED`. |
| Validação de campo, data muito no futuro, fuso inválido | `REFUSED` com o `code` já usado pela API (`LOG_DATE_TOO_FAR_IN_FUTURE`, `INVALID_TIMEZONE`, `INVALID_HABIT_SCHEDULE`, `VALIDATION_FAILED`). |

- `declaredAt` é aceito do cliente na criação, limitado a `min(declaredAt, agora)`; ausente significa agora. Nunca muda na correção. Na correção, `source` é ignorado (vale o da criação).
- "Mesmo conteúdo" compara os campos do contrato; para registros, sem `declaredAt`, `timezone` e `source`.

### Migração do modo sem conta

Usa o envio em lote, com as mesmas regras de [planos e limites](../../docs/produto/planos-e-limites.md#criar-conta-a-partir-do-modo-sem-conta): um ano de registros offline não caberia nos endpoints de gravação individual (120 requisições por minuto). O hábito não escolhido na migração é enviado já arquivado, com os registros declarados antes do arquivamento.

### Hábitos ocultados

Um hábito ocultado é enviado aos aparelhos como marcação de remoção `HIDDEN`, para que desapareça também da cópia local. Se a pessoa assinar novamente antes da remoção definitiva, o hábito e seus registros são reenviados.

## 14. Segurança e privacidade

- Somente HTTPS. CORS restrito à origem oficial da aplicação web.
- Proteção contra CSRF no endpoint de renovação por cookie.
- Dados criptografados em repouso pelo provedor de banco de dados.
- Logs sem senhas, tokens, e-mails completos, chaves ou conteúdo de observações.
- Arquivos da LGPD guardados com acesso restrito e apagados após a expiração.
- Procedimentos da LGPD e o prazo de remoção de hábitos arquivados a confirmar com orientação jurídica.

## 15. Operação

- Endpoints de saúde do Actuator para o provedor de hospedagem.
- Logs estruturados com identificador de requisição.
- Ambientes separados de desenvolvimento, teste e produção, com bancos e chaves independentes.
- Em produção, a API registra no início se o provedor de pagamento ativo é o simulado, para que isso nunca passe despercebido.

## 16. Testes

- Testes unitários das regras de domínio: limites por plano, contagem por dia, correção sem consumo de limite, escolha do hábito ativo, cálculo da data de remoção, recusa de uma segunda escolha e de reativação de hábito ocultado no gratuito.
- Testes de integração com Testcontainers: concorrência na verificação de limites, idempotência do `PUT` de registros, renovação e expiração de assinatura com período curto, bloqueio enquanto a escolha estiver pendente, ocultação nos endpoints de leitura, remoção de hábitos ocultados, geração do CSV, isolamento entre contas.
- Testes do backup: arquivo alterado, arquivo de outra conta, chave rotacionada, importação que ultrapassa o limite, importação repetida sem duplicação.
- Testes de segurança dos fluxos de autenticação: expiração, rotação e revogação de tokens.

## 17. Fora do escopo inicial

- Pagamentos reais (etapa 13). Assinaturas compradas no Android provavelmente exigirão o sistema de cobrança da Google Play; a web exigirá um provedor de pagamento. A decisão fica para essa etapa.
- Backup, importação e relatórios avançados (etapa 11).
- Envio de notificações pelo servidor (push).
- Login com provedores externos.

## 18. Pontos abertos

- Provedor de hospedagem, de banco de dados gerenciado e de gerenciamento de segredos.
- Serviço de envio de e-mail.
- Teto de hábitos armazenados por conta.
- Local de aplicação do limite de requisições (aplicação ou infraestrutura).
- Prazo de retenção das cópias de segurança do provedor. (A retenção das marcações de remoção está decidida em 90 dias, configurável por `SYNC_TOMBSTONE_RETENTION`.)
- Duração do período da assinatura simulada (padrão técnico de 30 dias, configurável por `SUBSCRIPTION_PERIOD`).
- Origem oficial de produção para `CORS_ALLOWED_ORIGINS`.

## 19. Implementação e dependências do MVP

- A allowlist CORS vem de `CORS_ALLOWED_ORIGINS`, com origens exatas separadas por vírgulas. Vazia por padrão significa que nenhuma origem cross-origin é liberada; curingas não são aceitos.
- O cookie web `refresh_token` é `HttpOnly`, `SameSite=Strict` e usa `Secure` por padrão. Refresh/logout por cookie também exigem `X-Refresh-Request: true`; o navegador deve usar uma origem CORS configurada.
- Cada resposta recebe `X-Request-Id` gerado pela API. O padrão de log inclui esse identificador e não registra senha, token, e-mail nem conteúdo de hábito.
- `/actuator/health` é o endpoint de saúde público. Os demais endpoints Actuator não são públicos.
- A recuperação de senha usa SMTP configurado por ambiente (`MAIL_HOST`, `MAIL_PORT`, credenciais e flags de autenticação/TLS, `MAIL_FROM` e `WEB_BASE_URL`); não há provedor externo específico escolhido. A confirmação de e-mail usa o mesmo SMTP; os avisos de remoção ainda não foram implementados. Limitação de requisições deve ser configurada na infraestrutura ou em etapa própria.
- A sincronização (seção 13): `GET` e `POST /sync/changes` estão implementados (versão, sequência e marcações, recebimento paginado, envio em lote); uma tarefa diária (`SyncTombstoneCleanupScheduler`, 02:45) remove as marcações mais velhas que `SYNC_TOMBSTONE_RETENTION`, uma transação por conta, e avança `sync_purged_through_seq` para o maior número removido (`resetRequired` por marcador anterior). O recebimento lê numa transação `REPEATABLE READ`; o envio trata cada item numa transação própria, com a conta travada, e usa `HABIT_REMOVED` como `code` de todo `GONE`. Uma exclusão repetida de entidade que já tem marcação `DELETED` responde `APPLIED`. O MVP não implementa importação CSV, backup, relatórios avançados, login externo, notificações push ou pagamento real. A compra Premium é sempre simulada.
