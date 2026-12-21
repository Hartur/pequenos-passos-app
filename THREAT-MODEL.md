# Modelo de ameaças: Pequenos Passos (rascunho)
<!-- threat-model-format: 1 -->

Este arquivo é um rascunho para revisão dos responsáveis pelo projeto. As prioridades e os fatos marcados como `(assumido)` não foram confirmados pelos responsáveis.

## Sistema

A API Spring Boot guarda contas, sessões, hábitos, registros, assinaturas simuladas e solicitações de exportação de dados.
A aplicação web Angular acessa a API e mantém o token de acesso em memória; o refresh token da web usa cookie.
O Android não faz parte deste escopo e deverá consumir a mesma API em uma etapa posterior.
Não há documentação no repositório que determine o provedor de hospedagem, a topologia, a exposição pública ou a política de backup.

## Principais

- P1 Visitante: controla requisições HTTP, dados de cadastro/login e tokens de confirmação ou recuperação que obtiver. `(assumido: pode alcançar os pontos de entrada publicados da API e da web)`
- P2 Pessoa autenticada: controla as requisições e identificadores enviados em sua sessão; é confiável apenas para acessar e alterar os próprios dados.
- P3 Operador da aplicação: controla configuração, implantação, segredos, banco, SMTP e origens CORS. Confiável para operar a infraestrutura e acessar os dados necessários à operação. `(assumido)`
- P4 Serviço de e-mail: recebe mensagens transacionais e as entrega aos endereços configurados. `(assumido: provedor externo sob contrato e configuração do operador)`

## Ativos

- A1 Credenciais de conta, hashes de senha, sessões e tokens de recuperação/confirmação.
- A2 Dados pessoais e de saúde comportamental declarados pela pessoa: hábitos, metas, registros, observações e fuso horário.
- A3 Integridade e isolamento dos dados entre contas, inclusive nos arquivos exportados.
- A4 Disponibilidade e integridade da API, do banco e das tarefas agendadas.
- A5 Segredos de assinatura JWT, credenciais do banco e credenciais SMTP.

## Desejado

- W1 `(assumido)` Uma pessoa não autenticada não obtém sessão nem dados privados de uma conta por meio dos fluxos de autenticação, confirmação ou recuperação. Onde: S1.
- W2 `(assumido)` Uma conta autenticada não lê, altera, apaga ou exporta dados pertencentes a outra conta, inclusive por troca de UUIDs. Onde: S2.
- W3 `(assumido)` Código executado no navegador não obtém refresh tokens da web por leitura de armazenamento acessível a scripts, e conteúdo controlado por uma pessoa não executa script com impacto sobre outra conta. Onde: S1, S3.
- W4 `(assumido)` Entrada controlada por visitantes ou contas não compromete os segredos, o banco ou a disponibilidade compartilhada do serviço. Onde: S1, S2, S4.
- W5 `(assumido)` Tokens e dados pessoais não aparecem em logs, respostas de erro ou arquivos acessíveis a outra conta. Onde: S1, S2, S4.

## Não desejado

Nenhuma exclusão de classes foi definida pelos responsáveis.

## Validação

- V1 `(assumido)` Um relato deve indicar o principal, a entrada controlada, a rota/caminho de código, o controle esperado e o dado ou ação que atravessa a fronteira.
- V2 `(assumido)` Para isolamento entre contas, demonstrar no código ou em teste de integração com contas fictícias que a conta A consegue acessar ou modificar um recurso da conta B.
- V3 `(assumido)` Não presumir exposição pública, proxy, política de CORS, proteção de rede, configuração de produção ou propriedades do provedor. Quando depender desses fatos, registrar exatamente o que falta verificar.
- V4 O `backend-api/AGENTS.md` exige testes de integração com PostgreSQL real ao alterar autenticação ou limites de plano; a especificação técnica do backend documenta esses limites e os fluxos de conta.

## Superfícies

### S1 Autenticação, conta e sessão

- paths: `backend-api/src/main/java/app/pequenos/passos/api/auth/**`, `backend-api/src/main/java/app/pequenos/passos/api/security/**`, `backend-api/src/main/java/app/pequenos/passos/api/account/**`
- reached by: P1, P2, P3, P4
- input: credenciais, e-mail, senha, tokens de confirmação/recuperação, refresh token, cabeçalhos e alterações de perfil/senha.
- invariants:
  - Tokens de acesso são aceitos somente com assinatura HMAC válida, algoritmo/tipo esperados, emissor esperado e expiração futura. Enforced: `security/AccessTokenService.java` `validateAccessToken`.
  - O filtro de autenticação deriva o principal do token Bearer validado. Enforced: `security/AccessTokenFilter.java` `doFilterInternal`.
  - Refresh tokens são armazenados como hash; a senha usa BCrypt com fator 12. Enforced: `auth/AuthService.java` `issueSession`; `security/SecurityConfiguration.java` `passwordEncoder`.
  - A documentação OpenAPI só abre com e-mail e senha (HTTP Basic) de conta com e-mail confirmado listada em `ADMIN_EMAILS`; e-mail desconhecido também custa uma verificação BCrypt. Enforced: `security/ApiDocumentationSecurityConfiguration.java`. Cada recurso da página verifica a senha (sem sessão nem limite de tentativas, como o `/auth/login`). `(assumido: aceitável para uso raro por administradores)`
  - Na resposta WEB, o refresh token é enviado em cookie HttpOnly, SameSite Strict e Secure conforme configuração. Enforced: `auth/AuthController.java` `refreshCookie`.

### S2 Recursos pertencentes à conta

- paths: `backend-api/src/main/java/app/pequenos/passos/api/habit/**`, `backend-api/src/main/java/app/pequenos/passos/api/habitlog/**`, `backend-api/src/main/java/app/pequenos/passos/api/report/**`, `backend-api/src/main/java/app/pequenos/passos/api/plan/**`, `backend-api/src/main/java/app/pequenos/passos/api/subscription/**`, `backend-api/src/main/java/app/pequenos/passos/api/dataexport/**`
- reached by: P2, P3; P1 alcança somente rotas que a configuração torna públicas.
- input: identificadores de hábitos, registros e exportações, filtros de período, dados de hábito/registro e comandos de assinatura.
- invariants:
  - Requisições não públicas exigem autenticação, e a configuração é stateless. Enforced: `security/SecurityConfiguration.java` `securityFilterChain`.
  - Consultas e operações de hábitos/registros usam o identificador da conta autenticada para localizar os dados. Enforced: `habit/HabitService.java` métodos de acesso; `habitlog/HabitLogService.java` `findOwnedHabit` e `findOwnedHabitForUpdate`.
  - Solicitações e downloads de exportação são localizados pelo identificador da conta autenticada junto ao ID da solicitação. Enforced: `dataexport/DataExportService.java` `findOwned`.
  - A especificação determina que limites de plano são aplicados pela API e que alterações que consomem limite são verificadas na mesma transação da gravação. Enforced: `plan/PlanLimitService.java` `lockPlanForLimitCheck` e serviços de domínio correspondentes.

### S3 Aplicação web no navegador

- paths: `web-app/src/**`
- reached by: P1, P2
- input: formulários, parâmetros da URL, conteúdo recebido da API e scripts executados na origem da aplicação.
- invariants:
  - O token de acesso é guardado em signal de memória e não em armazenamento persistente do navegador. Enforced: `core/auth/auth.ts` `Auth.accessToken`.
  - A interface aplica guardas de navegação para telas autenticadas; essas guardas são conveniência de interface e não substituem autorização na API. Enforced: `core/auth/auth-guard.ts` e `app/app.routes.ts`.
  - Chamadas à API incluem credenciais de cookie e o interceptor anexa o Bearer quando há token em memória. Enforced: `core/auth/auth-interceptor.ts` `authInterceptor`.

### S4 Tarefas agendadas e processamento assíncrono

- paths: `backend-api/src/main/java/app/pequenos/passos/api/dataexport/**`, `backend-api/src/main/java/app/pequenos/passos/api/subscription/**`
- reached by: P2 por dados que persistiu e P3 pela configuração/execução do serviço.
- input: solicitações de exportação e estado de contas/assinaturas persistido; configurações de SMTP, banco e período.
- invariants:
  - A geração de exportação recebe o ID da conta associado à solicitação e busca a solicitação por ambos os IDs. Enforced: `dataexport/DataExportGenerationService.java` `generate`.
  - O provedor inicial de pagamento é simulado e não contata um processador real. Enforced: `subscription/SimulatedPaymentGateway.java` `approvePremiumSubscription`.

## Invariantes globais

- G1 Segredos e credenciais são fornecidos por configuração de ambiente, e o segredo JWT exige pelo menos 256 bits. Enforced: `backend-api/src/main/resources/application.yml`; `security/AccessTokenService.java` construtor.
- G2 A origem autorizada para CORS é configurada por ambiente; a API aceita credenciais e limita origens à lista configurada. Enforced: `security/SecurityConfiguration.java` `corsConfigurationSource`.
