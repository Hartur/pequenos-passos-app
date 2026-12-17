# Auditoria de consistência da documentação

> **Retrato histórico** (commit `33bdd3c`). Contagens, inventário e achados refletem a documentação daquela data. Depois dela, os documentos de arquitetura e planejamento passaram para `android-app/docs/` (caminhos atualizados abaixo) e o escopo de conta e assinatura mudou, o que torna o DOC-009 desatualizado. As decisões P-1 a P-5 devem ser conferidas antes do incremento de notificações. Não é fonte de regras. O ODT e o PNG de identidade visual citados abaixo estão agora em `docs/identidade visual/V001_backup/` e foram superados pela [identidade visual](docs/identidade%20visual/README.md) com a paleta sálvia.

## 1. Resumo executivo

Foram analisados **9 arquivos**: `AGENTS.md` e os oito arquivos de `docs/` (seis Markdown, um ODT e uma imagem PNG). Todos estavam acessíveis. O ODT foi extraído e lido; a imagem foi inspecionada visualmente.

A documentação tem uma hierarquia razoavelmente clara: `AGENTS.md` orienta agentes, `roadmap.md` autoriza etapas, `product-spec.md` registra visão e hipóteses, e os documentos especializados separam protótipo, produto, planejamento e arquitetura. Não encontrei contradições incontornáveis entre essas fontes. Encontrei, porém, fronteiras pouco precisas entre o que a especificação de notificações descreve e o que o MVP prioriza, além de regras de produto e detalhes técnicos ainda insuficientes para implementação interoperável.

Os riscos principais são implementações divergentes de adiamento e complementação, comportamento inconsistente em registros concorrentes ou repetidos e perda de fidelidade temporal no histórico. Há também uma diferença de representação entre a imagem de referência e os estados de registro previstos por texto.

## 2. Inventário documental

| Documento | Propósito e responsabilidades identificados |
|---|---|
| `AGENTS.md` | Instruções de trabalho, princípios de produto, limites técnicos e indicação da autoridade dos documentos. |
| `docs/roadmap.md` | Sequência de etapas, escopo autorizado, prioridades e itens fora do escopo inicial. |
| `docs/product-spec.md` | Visão do produto, princípios, fundamentação, funcionalidades planejadas, hipóteses comerciais e direção técnica conceitual. |
| `docs/produto/telas-e-interacoes.md` | Conteúdo e estados do protótipo visual; delimita que notificações têm especificação própria. |
| `docs/produto/notificacoes-e-registro-rapido.md` | Regras de produto para configuração, ações de notificação, complementação e histórico. |
| `android-app/docs/planejamento/mvp-notificacoes-e-registro-rapido.md` | Critérios de aceitação e prioridade do incremento de notificações. |
| `android-app/docs/arquitetura/notificacoes-e-persistencia-local.md` | Restrições técnicas para agendamento, ações, persistência, navegação e idempotência. |
| `docs/identidade visual/V001_backup/Identidade visual do Pequenos Passos.odt` | Direção visual proposta, referências de estilo, paleta candidata e necessidades de validação. |
| `docs/identidade visual/V001_backup/Identidade Visual do app.png` | Referência visual do app com telas de cadastro de atividade, Hoje e progresso. Não define regras funcionais em texto. |

Não foram encontrados outros arquivos em `docs/`. Nenhum arquivo ficou sem análise. O ODT menciona referências visuais externas (por exemplo, UIworkshop e Dribbble), mas os materiais externos não fazem parte do conjunto local auditado; a imagem PNG local foi examinada. `recomendacoes.md` não existia no início da auditoria.

## 3. Problemas identificados

### DOC-001 — Fronteira indefinida entre escopo básico e personalização de lembretes

- **Categoria:** indefinição
- **Severidade:** alta
- **Documentos envolvidos:** `docs/produto/notificacoes-e-registro-rapido.md`, seção 2; `android-app/docs/planejamento/mvp-notificacoes-e-registro-rapido.md`, seção Priorização; `docs/roadmap.md`, incremento documentado e Fora do escopo inicial.
- **Evidências:** o documento de produto permite configurar horário, dias da semana e duração de adiamento; o planejamento manda começar pelo fluxo básico e posterga “personalizações avançadas de horários” e múltiplas notificações; o roadmap fala em configuração e desativação por hábito, sem dizer quais opções configuráveis cabem no primeiro incremento. Não há definição do que diferencia horário básico de personalização avançada.
- **Impacto:** escopo e critérios de conclusão podem variar entre implementação, testes e revisão de produto; a equipe pode implementar opções que o planejamento pretendia adiar ou deixar de fora algo considerado essencial.
- **Recomendação:** explicitar no documento de planejamento quais campos/opções fazem parte do MVP e quais ficam para etapa posterior, referenciando a especificação de produto para os comportamentos detalhados.
- **Decisão necessária:** definir o conjunto mínimo de configuração de lembrete que o incremento deve entregar.

### DOC-002 — Adiamento sem duração definida

- **Categoria:** indefinição
- **Severidade:** alta
- **Documentos envolvidos:** `docs/produto/notificacoes-e-registro-rapido.md`, seção 3 (“Adiar”); `android-app/docs/planejamento/mvp-notificacoes-e-registro-rapido.md`, critérios 2 e 7; `android-app/docs/arquitetura/notificacoes-e-persistencia-local.md`, considerações técnicas.
- **Evidências:** a regra de produto diz “conforme a opção de adiamento escolhida ou uma duração padrão configurável”, mas não enumera opções nem define o padrão; o planejamento exige que adiar não registre sucesso ou falha, mas não define quando reaparece. A arquitetura apenas cita considerar adiamento.
- **Impacto:** comportamentos e testes de adiamento não podem ser determinados de forma reproduzível; diferentes implementações podem reagendar para prazos distintos ou não reagendar.
- **Recomendação:** registrar a duração padrão e se haverá escolhas de adiamento no MVP; alinhar os critérios de aceitação a essa decisão. Se escolhas configuráveis forem futuras, remover essa expectativa do escopo inicial e deixar a especificação como comportamento futuro.
- **Decisão necessária:** escolher duração padrão e decidir se o usuário poderá escolher outras durações no MVP.

### DOC-003 — Preferência de complementação tem escopo e regra de edição ambíguos

- **Categoria:** incongruência
- **Severidade:** média
- **Documentos envolvidos:** `docs/produto/notificacoes-e-registro-rapido.md`, seções 2 e 6; `android-app/docs/planejamento/mvp-notificacoes-e-registro-rapido.md`, critério 4.
- **Evidências:** a seção 2 associa a opção de abrir para detalhes à configuração do lembrete por hábito e diz que ela poderá ser desativada “nas configurações do aplicativo”; a seção 6 a chama de preferência nas configurações, sem indicar se global ou individual. O planejamento exige respeitar a preferência, sem definir precedência ou herança.
- **Impacto:** UI, persistência e testes podem tratar a preferência como global ou por hábito, gerando experiências diferentes e migrações posteriores se o escopo mudar.
- **Recomendação:** definir uma única fonte de configuração (global ou por hábito), o padrão e eventual precedência. Atualizar a outra seção para apontar a regra canônica, sem duplicá-la.
- **Decisão necessária:** determinar se a preferência é global, individual por hábito ou global com exceção por hábito.

### DOC-004 — Tempo da atividade e tempo da declaração não estão definidos no modelo

- **Categoria:** lacuna
- **Severidade:** alta
- **Documentos envolvidos:** `docs/produto/notificacoes-e-registro-rapido.md`, seções 3, 6 e 7; `docs/product-spec.md`, seção 6 (HabitLog); `android-app/docs/planejamento/mvp-notificacoes-e-registro-rapido.md`, critérios 3, 5 e 6.
- **Evidências:** a especificação exige distinguir o horário em que a atividade ocorreu do horário em que o resultado foi informado e diz que o horário do toque não deve ser apresentado como horário exato da execução. O modelo conceitual `HabitLog` lista uma data, mas não identifica separadamente instante da atividade, instante de declaração, fuso horário ou qual data determina o agrupamento diário. Os critérios de aceitação também não verificam essa distinção.
- **Impacto:** registros feitos com atraso podem aparecer no dia ou horário errado, afetando calendário, relatórios e recomendações; a persistência e os testes ficam sujeitos a interpretações diferentes.
- **Recomendação:** documentar os campos temporais necessários e sua semântica (inclusive o que ocorre quando o usuário não informa quando realizou a atividade) na fonte de verdade do modelo de dados; acrescentar critério verificável de histórico e fuso/agrupamento diário.
- **Decisão necessária:** definir se o MVP aceitará data/horário da atividade informado pelo usuário ou se armazenará somente o instante da declaração com apresentação explícita dessa limitação.

### DOC-005 — Tratamento de duplicidade e concorrência não tem regra de resolução

- **Categoria:** indefinição
- **Severidade:** alta
- **Documentos envolvidos:** `docs/produto/notificacoes-e-registro-rapido.md`, seção 6; `android-app/docs/planejamento/mvp-notificacoes-e-registro-rapido.md`, critério 8; `android-app/docs/arquitetura/notificacoes-e-persistencia-local.md`, Idempotência.
- **Evidências:** produto menciona toques repetidos, notificações antigas e alterações simultâneas no app; planejamento apenas exige que toques repetidos não criem duplicatas; arquitetura exige idempotência, mas não define identidade/chave do evento, janela de validade, tratamento de ação tardia nem qual alteração prevalece quando app e notificação registram resultados diferentes.
- **Impacto:** duplicatas ou sobrescritas podem ocorrer em situações comuns de corrida, e os testes não têm resultado esperado inequívoco.
- **Recomendação:** especificar uma chave idempotente estável para a ocorrência do lembrete, o comportamento de ações antigas e a regra de conflito com registro/edição já feito no app; refletir os casos nos critérios de aceitação.
- **Decisão necessária:** definir a política de conflito quando a notificação antiga e uma alteração mais recente no app se referirem ao mesmo hábito e período.

### DOC-006 — Ciclo de vida de lembretes e hábitos tem lacunas de comportamento

- **Categoria:** lacuna
- **Severidade:** média
- **Documentos envolvidos:** `docs/produto/notificacoes-e-registro-rapido.md`, seções 2 e 3; `android-app/docs/arquitetura/notificacoes-e-persistencia-local.md`; `docs/produto/telas-e-interacoes.md`, seção Hábitos.
- **Evidências:** os documentos cobrem ativar/desativar, adiamento e limitações após reinicialização, mas não dizem o que ocorre com lembretes já agendados ao editar dias/horários, desativar, excluir ou arquivar um hábito. O protótipo prevê remoção de hábitos, mas não conecta a remoção ao ciclo de vida do lembrete.
- **Impacto:** lembretes obsoletos podem continuar aparecendo ou deixar de ser reagendados; a remoção de um hábito pode deixar notificações que abrem um registro inválido.
- **Recomendação:** adicionar regras de cancelamento/reagendamento por alteração, desativação e remoção, incluindo destino de ações de uma notificação já exibida. Manter implementação Android específica no documento de arquitetura e comportamento observável no documento de produto.
- **Decisão necessária:** dizer se remover hábito apaga ou preserva histórico e como uma notificação já exibida deve se comportar após remoção/arquivamento.

### DOC-007 — A referência visual não mostra todos os estados de registro especificados

- **Categoria:** lacuna
- **Severidade:** baixa
- **Documentos envolvidos:** `docs/identidade visual/V001_backup/Identidade Visual do app.png`; `docs/produto/telas-e-interacoes.md`, seções Hoje e Registros; `docs/product-spec.md`, seção 2; `docs/produto/notificacoes-e-registro-rapido.md`, seção 5.
- **Evidências:** a imagem mostra itens com marcação visual concluída ou círculo vazio, e gráficos com barras e contagens. Os textos definem estados “parcialmente realizado” e “sem registro” e exigem distingui-los. A imagem não apresenta uma representação inequívoca de parcial nem diferenciação visual explícita entre sem registro e não cumprido.
- **Impacto:** se a referência for usada diretamente no protótipo ou implementação, a ausência de registro pode ser confundida com falha ou a execução parcial pode não ter affordance visual, contrariando princípios centrais do produto.
- **Recomendação:** atualizar a referência ou acompanhá-la de anotação de estados, incluindo concluído, parcial, não cumprido e sem registro; confirmar que gráficos e ícones não dependem apenas de cor.
- **Decisão necessária:** nenhuma decisão de produto é necessária para preservar os estados já definidos; cabe escolher como representá-los visualmente e validar acessibilidade.

### DOC-008 — Direção visual ainda não é especificação verificável

- **Categoria:** indefinição
- **Severidade:** baixa
- **Documentos envolvidos:** `docs/identidade visual/V001_backup/Identidade visual do Pequenos Passos.odt`, seções de paleta e síntese; `docs/identidade visual/V001_backup/Identidade Visual do app.png`.
- **Evidências:** o ODT qualifica os códigos de cor como candidatos e exige teste de contraste, dimensões, estados e adaptação ao tema escuro antes da implementação. Também descreve consistência de componentes e acessibilidade como diretrizes, sem critérios mensuráveis ou indicação de decisão aprovada. A imagem ilustra uma tela clara, não o tema escuro nem todos os estados.
- **Impacto:** designers e implementação podem interpretar valores, estados e acessibilidade de maneiras diferentes; cores de categorias podem ser inconsistentes ou insuficientes para contraste.
- **Recomendação:** antes da etapa visual autorizada, registrar no documento de identidade quais tokens foram aprovados, contraste mínimo/uso de texto e ícones, tema escuro e estados de interação; manter a imagem identificada como referência exploratória até essa validação.
- **Decisão necessária:** aprovar ou ajustar a paleta e definir o suporte ao tema escuro quando a etapa de protótipo/design system for priorizada.

### DOC-009 — Protótipo apresenta capacidades de conta sem separar totalmente o estado demonstrativo do fluxo funcional

- **Categoria:** estrutura
- **Severidade:** baixa
- **Documentos envolvidos:** `docs/produto/telas-e-interacoes.md`, seções Escopo e estados futuros e Mais; `docs/product-spec.md`, seções 5 e 8; `docs/roadmap.md`, etapas 9 e 10.
- **Evidências:** o documento de telas corretamente diz que conta, assinatura e sincronização são estados de protótipo e não autorizam implementação. Na mesma especificação, “Mais” lista alterar senha, estados de assinatura e estados de nuvem como conteúdo da tela. A visão classifica conta, sincronização e monetização como possibilidades/hipóteses futuras, e o roadmap condiciona essas etapas a validação e autorização. A ressalva existe, mas não está junto a cada requisito de tela nem distingue claramente tela simulada de fluxo executável.
- **Impacto:** uma leitura isolada da seção de telas pode ser interpretada como requisito de produto atual, levando a escopo prematuro ou a protótipo que sugere capacidades não disponíveis.
- **Recomendação:** rotular explicitamente esses itens como estados demonstrativos do protótipo e incluir uma referência cruzada local à etapa que condiciona qualquer implementação. Não remover conteúdo de validação do protótipo.
- **Decisão necessária:** nenhuma; a restrição de autorização já está estabelecida no roadmap.

## 4. Pontos que exigem decisão

### P-1 — Configuração mínima de lembretes no MVP (DOC-001)

- **Alternativa A:** incluir horário e dias da semana por hábito já no MVP. Vantagem: atende à configuração descrita no produto; desvantagem: amplia escopo e testes de agendamento.
- **Alternativa B:** começar com configuração mais simples e adiar opções detalhadas. Vantagem: alinhada à prioridade de fluxo básico; desvantagem: exige explicitar quais opções básicas permanecem.
- **Recomendação:** decidir e registrar uma lista fechada de campos no planejamento antes de iniciar o incremento.

### P-2 — Duração do adiamento (DOC-002)

- **Alternativa A:** uma duração padrão fixa. Vantagem: comportamento e validação simples; desvantagem: menor controle do usuário.
- **Alternativa B:** escolhas de duração no momento do adiamento. Vantagem: flexibilidade; desvantagem: mais interação e maior escopo.
- **Alternativa C:** duração configurável nas preferências. Vantagem: adaptação individual; desvantagem: aumenta configuração e conflita com a prioridade de fluxo básico até ser explicitamente incluída.
- **Recomendação:** para o escopo mínimo, definir uma duração padrão; expandir opções somente se a validação justificar.

### P-3 — Escopo da preferência de complementação (DOC-003)

- **Alternativa A:** preferência global. Vantagem: simples de compreender e implementar; desvantagem: não permite variar por hábito.
- **Alternativa B:** preferência por hábito. Vantagem: maior controle contextual; desvantagem: mais configuração e estados.
- **Alternativa C:** preferência global com substituição por hábito. Vantagem: flexível; desvantagem: requer regra clara de herança e UI mais complexa.
- **Recomendação:** escolher A para reduzir escopo do MVP, salvo evidência de que hábitos distintos exijam fluxos diferentes.

### P-4 — Semântica temporal e conflito entre registro atrasado e edição no app (DOC-004 e DOC-005)

- **Alternativa A:** salvar apenas o instante da declaração, identificado como tal. Vantagem: dado simples e honesto; desvantagem: não responde quando a atividade ocorreu.
- **Alternativa B:** permitir informar data/horário da atividade além do instante automático de declaração. Vantagem: histórico temporal mais fiel; desvantagem: fluxo e validação mais complexos.
- **Recomendação:** preservar sempre o instante de declaração; decidir se o usuário poderá informar o momento da atividade. Em paralelo, definir regra explícita de conflito/idempotência antes de implementação, sem inferir qual edição deve prevalecer.

### P-5 — Remoção de hábito e notificações existentes (DOC-006)

- **Alternativa A:** remoção cancela notificações e preserva o histórico. Vantagem: continuidade histórica; desvantagem: exige estados de hábito removido/arquivado.
- **Alternativa B:** remoção cancela notificações e também remove registros. Vantagem: exclusão mais completa; desvantagem: destrói histórico e deve ser explicitamente confirmada.
- **Recomendação:** preservar histórico e cancelar lembretes futuros ao remover; definir a interação de notificações já exibidas e confirmar o comportamento destrutivo com o usuário antes de especificá-lo.

## 5. Plano de correção priorizado

1. **Fechar o escopo do incremento no planejamento**: especificar opções de configuração e duração de adiamento. Relacionado a **DOC-001, DOC-002**. Depende das decisões P-1 e P-2.
2. **Definir semântica do registro e concorrência**: decidir campos/semântica temporal, chave idempotente e regra de conflito; alinhar modelo conceitual e critérios. Relacionado a **DOC-004, DOC-005**. Depende de P-4.
3. **Definir ciclo de vida dos lembretes**: desativação, edição, remoção/arquivamento e notificações já publicadas; documentar comportamento de produto e restrição técnica. Relacionado a **DOC-006**. Depende de P-5.
4. **Resolver localização da preferência de complementação** e sincronizar produto e planejamento. Relacionado a **DOC-003**. Depende de P-3.
5. **Anotar estados visuais faltantes e acessibilidade** na referência/protótipo. Relacionado a **DOC-007**. Pode avançar sem decisões funcionais novas.
6. **Formalizar tokens e requisitos de tema/contraste** quando a etapa visual for priorizada. Relacionado a **DOC-008**.
7. **Rotular estados demonstrativos de conta** nas telas e manter referência à autorização futura. Relacionado a **DOC-009**; correção de baixo risco, sem alterar o escopo vigente.

## 6. Mapa de responsabilidades documentais

| Categoria | Fonte de verdade recomendada | Sobreposição ou ajuste |
|---|---|---|
| Princípios, visão, fundamentação e hipóteses do produto | `docs/product-spec.md` | `AGENTS.md` resume princípios operacionais; deve continuar apontando para a visão, sem repetir sua fundamentação. |
| Etapas autorizadas, prioridade e fora de escopo | `docs/roadmap.md` | `AGENTS.md` referencia o roadmap. O planejamento do incremento detalha critérios, mas sua prioridade deve permanecer subordinada à etapa autorizada. |
| Estados e conteúdo das telas de protótipo | `docs/produto/telas-e-interacoes.md` | PNG e ODT são referências visuais; não devem ser usados como autoridade para regra de negócio ausente. |
| Comportamento esperado de notificações e registros | `docs/produto/notificacoes-e-registro-rapido.md` | Manter aqui as regras canônicas; roadmap e planejamento devem resumir e referenciar. |
| Critérios de aceitação e ordem do incremento | `android-app/docs/planejamento/mvp-notificacoes-e-registro-rapido.md` | Precisa explicitar fronteira MVP/futuro e referenciar regras sem reescrevê-las. |
| Restrições e decisões de implementação Android/local | `android-app/docs/arquitetura/notificacoes-e-persistencia-local.md` | Definir aqui mecanismos, persistência e idempotência técnica, alinhados ao comportamento definido no produto. |
| Direção visual, tokens e acessibilidade | ODT de identidade visual, evoluído para especificação aprovada | A imagem deve permanecer referência; o ODT já diferencia proposta de decisão final, mas carece de critérios de aprovação. |
| Instruções para agentes e limites gerais | `AGENTS.md` | Está adequadamente posicionado como índice de autoridade e processo; preservar sua função concisa. |

As sobreposições mais relevantes são os resumos de escopo entre roadmap, planejamento e produto e a presença de estados de conta na especificação de telas, apesar de serem demonstrativos. A organização atual é compreensível; a principal melhoria é tornar explícito o vínculo entre comportamentos canônicos, critérios MVP e limitações técnicas.

## 7. Conclusão

A documentação oferece princípios consistentes e uma boa separação inicial de responsabilidades, mas **ainda não é suficientemente precisa para implementar notificações e registro rápido sem decisões e interpretações divergentes**. Antes desse incremento, devem ser resolvidos o escopo mínimo de configuração, o adiamento, a semântica temporal, a idempotência/conflitos e o ciclo de vida dos lembretes (DOC-001, DOC-002, DOC-004, DOC-005 e DOC-006). A preferência de complementação (DOC-003) também deve ser definida para evitar decisões incompatíveis entre interface e persistência.

Persistem riscos menores de representação visual de estados centrais e de uso de telas demonstrativas como requisitos funcionais (DOC-007 a DOC-009). Esses pontos podem ser corrigidos nas etapas de protótipo e especificação visual, respeitando as etapas e autorizações registradas no roadmap. Esta auditoria não altera nem implementa as recomendações.
