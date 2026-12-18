# Versão inicial do Android — plano de implementação

Este documento organiza a implementação das etapas 9 e 10 do [roadmap](../../../docs/roadmap.md) em incrementos pequenos, cada um compilável e testado. Regras de negócio ficam em [docs/](../../../docs/); restrições técnicas em [arquitetura](../arquitetura/); disposição das telas em [layout](../layout.md). A referência de comportamento das telas é a aplicação web já implementada (`web-app/src/app/features/`), adaptada ao celular.

## Escopo deste plano

Os incrementos 1 a 8 não dependiam de decisões de produto ou arquitetura difíceis de reverter e estão **concluídos**. Os incrementos 9 a 17 acrescentam o modo com conta, decidido em 18/12 (D1), a revisar.

| # | Incremento | Situação | Resultado |
|---|---|---|---|
| 1 | Projeto e tema | Concluído | Projeto Gradle (Kotlin, Compose, Room, ViewModel, StateFlow, Coroutines) com Gradle Wrapper, tema da paleta sálvia e navegação inferior com Hoje, Hábitos, Registros e Mais. |
| 2 | Domínio e persistência local | Concluído | Entidades de hábito e registro no Room com UUID gerado no aparelho, data local e fuso, versão e estado de sincronização reservados para o modo com conta; regras puras de limites do plano gratuito, programação por dia da semana, resultado pela quantidade e relatório simples, com testes. |
| 3 | Hábitos e Editar hábito | Concluído | Listar, criar, editar, arquivar e excluir hábitos; mensagem neutra de limite; card de lembrete no editor. |
| 4 | Hoje e Detalhar | Concluído | Seletor da semana, resumo do dia, cards com check, "Não fiz", desmarcar e a folha de complementação; convite para criar conta sem bloquear o registro. |
| 5 | Registros | Concluído | Períodos semana, mês e ano; filtro por hábito; estatísticas e gráfico de barras empilhadas; lista dos últimos dias. |
| 6 | Mais (sem conta) | Concluído | Explicação de que os dados ficam somente no aparelho, estado de sincronização "sem conta" e preferência de abrir a complementação após o registro pela notificação. |
| 7 | Notificações e registro rápido | Concluído | Lembretes por hábito, ações Cumpri, Não cumpri e Adiar, idempotência, reagendamento após reinicialização e permissão de notificações, conforme os 10 critérios do [MVP](mvp-notificacoes-e-registro-rapido.md). |
| 8 | Edição rápida, remover vários e tabela de dados | Concluído | Edição rápida de dias e meta no card, exclusão de vários hábitos e tabela de dados recolhível em Registros. |
| 9 | Rede e sessão | Concluído | Cliente HTTP, JSON, erros da API, armazenamento cifrado de tokens e chamadas de autenticação. |
| 10 | Banco por modo e estado de sincronização | Concluído | Um banco por modo; `serverVersion`, pendências e exclusão como marca no modo conta. |
| 11 | Telas de acesso | Concluído | Entrar, criar conta, confirmar e-mail (código de 5 números) e recuperar senha, a partir de Mais e Hoje; ao entrar, abre o banco da conta. |
| 12 | Motor de sincronização | Concluído | Envio em lote, recebimento incremental, pendências e WorkManager. |
| 13 | Migração do modo sem conta | Concluído | Depois de entrar e da primeira leitura da conta, pergunta e leva hábitos e registros locais para a conta como pendentes de envio; o banco sem conta só é esvaziado depois da cópia. |
| 14 | Mais com conta | Concluído | Estado e pendências da sincronização, sair da conta e excluir conta. |
| 15 | Assinatura, limites premium e escolha do hábito | Concluído | Assinar, cancelar, limites do premium e tela de escolha após o fim do premium. |
| 16 | Meus dados (LGPD) | Concluído | Solicitar, acompanhar e salvar o arquivo (ZIP de CSVs) onde a pessoa escolher, a partir de Mais e da tela de escolha do hábito. |
| 17 | Validação integrada | Pendente | Mesmo hábito acompanhado pelo Android e pela web, de ponta a ponta. |

Os incrementos 9 a 17 seguem as restrições de [modo com conta e sincronização](../arquitetura/modo-conta-e-sincronizacao.md); o contrato do servidor está na [especificação da API](../../../backend-api/docs/especificacao.md#13-sincronização). O backend implementa o contrato em etapas próprias e paralelas, e os incrementos 9 a 16 são escritos contra o contrato com servidor simulado; o 17 espera as duas trilhas.

## Fora deste plano

- Editar perfil e trocar senha no aplicativo (feitos pela web).
- Backup e importação, relatórios avançados (etapa 11) e pagamentos reais (etapa 13).
- Links do e-mail abrindo o aplicativo, login com Google e push do servidor.
- Sincronizar lembretes ou preferências; várias contas no mesmo aparelho.

## Validação de cada incremento

- `./gradlew build` (compilação, testes unitários e lint) sem falhas.
- Regras de negócio cobertas por testes unitários; os casos de teste da web (`*.spec.ts` de hoje e registros) servem de referência para manter o mesmo comportamento.
- Textos da interface em português do Brasil; identificadores em inglês.
