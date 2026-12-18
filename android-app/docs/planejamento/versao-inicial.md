# Versão inicial do Android — plano de implementação

Este documento organiza a implementação das etapas 9 e 10 do [roadmap](../../../docs/roadmap.md) em incrementos pequenos, cada um compilável e testado. Regras de negócio ficam em [docs/](../../../docs/); restrições técnicas em [arquitetura](../arquitetura/); disposição das telas em [layout](../layout.md). A referência de comportamento das telas é a aplicação web já implementada (`web-app/src/app/features/`), adaptada ao celular.

## Escopo deste plano

Entra agora o que não depende de decisões de produto ou arquitetura difíceis de reverter:

| # | Incremento | Resultado |
|---|---|---|
| 1 | Projeto e tema | Projeto Gradle (Kotlin, Compose, Room, ViewModel, StateFlow, Coroutines) com Gradle Wrapper, tema da paleta sálvia e navegação inferior com Hoje, Hábitos, Registros e Mais. |
| 2 | Domínio e persistência local | Entidades de hábito e registro no Room com UUID gerado no aparelho, data local e fuso, versão e estado de sincronização reservados para o modo com conta; regras puras de limites do plano gratuito, programação por dia da semana, resultado pela quantidade e relatório simples, com testes. |
| 3 | Hábitos e Editar hábito | Listar, criar, editar, arquivar e excluir hábitos; mensagem neutra de limite; card de lembrete no editor (dados guardados, agendamento no incremento 7). |
| 4 | Hoje e Detalhar | Seletor da semana, resumo do dia, cards com check, "Não fiz", desmarcar e a folha de complementação; convite para criar conta sem bloquear o registro. |
| 5 | Registros | Períodos semana, mês e ano; filtro por hábito; estatísticas e gráfico de barras empilhadas; lista dos últimos dias. |
| 6 | Mais (sem conta) | Explicação de que os dados ficam somente no aparelho, estado de sincronização "sem conta" e preferência de abrir a complementação após o registro pela notificação. |
| 7 | Notificações e registro rápido | Lembretes por hábito, ações Cumpri, Não cumpri e Adiar, idempotência, reagendamento após reinicialização e permissão de notificações, conforme os 10 critérios do [MVP](mvp-notificacoes-e-registro-rapido.md). |

## Fora deste plano, aguardando decisão

- **Modo com conta, sincronização e migração do modo sem conta.** A API ainda não implementa `/sync/changes` (seção 17 da [especificação da API](../../../backend-api/docs/especificacao.md)), e as regras de migração, saída da conta e conflitos estão marcadas como proposta a validar. O modelo local já nasce preparado (UUID do cliente, versão e estado de sincronização), para que a sincronização seja acrescentada sem migração de dados.
- **Telas de acesso e assinatura.** Dependem do modo com conta.

## Validação de cada incremento

- `./gradlew build` (compilação, testes unitários e lint) sem falhas.
- Regras de negócio cobertas por testes unitários; os casos de teste da web (`*.spec.ts` de hoje e registros) servem de referência para manter o mesmo comportamento.
- Textos da interface em português do Brasil; identificadores em inglês.
