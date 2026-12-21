# Layout do aplicativo Android

Este documento descreve a disposição das telas de celular desenhadas na [identidade visual](../../docs/identidade%20visual/README.md) (paleta sálvia). Cores, tipografia, raios e ícones estão naquele documento e não são repetidos aqui. Conteúdo e estados das telas seguem [telas e interações](../../docs/produto/telas-e-interacoes.md); o desenho define apenas a disposição. O que o desenho traz e diverge das regras ou do escopo está em [divergências a decidir](../../docs/identidade%20visual/README.md#divergências-a-decidir) e não deve ser implementado até haver decisão.

As telas foram desenhadas em 390 × 844 ([visualizar](../../docs/identidade%20visual/mobile-app-layout/Pequenos%20Passos%20%E2%80%94%20telas%20%28paleta%20s%C3%A1lvia%29.html); [fontes](../../docs/identidade%20visual/mobile-app-layout/telas/)).

## Estrutura geral

- **Barra inferior** fixa, com 84 px de altura e os quatro destinos (Hoje, Hábitos, Registros e Mais), cada um com ícone e rótulo. O destino atual recebe um indicador arredondado de 56 × 30 atrás do ícone.
- **Telas sem barra inferior:** Editar hábito, Assinatura e as telas de acesso. Elas têm um link de voltar no topo e, quando há uma ação principal, um rodapé fixo com o botão, separado do conteúdo por uma borda.
- **Área rolável** com margens de 28/20/24 px nas telas principais e de 16/20/24 px nas telas com voltar. Espaço de 16 a 20 px entre blocos.
- **Alvos de toque** de pelo menos 44 px.

## Telas

| Tela | Disposição |
|---|---|
| Hoje | Cabeçalho com avatar, data e cumprimento; seletor da semana (segunda a domingo) com uma bolinha de estado por dia, dias futuros com borda tracejada, visíveis mas sem registro; resumo do dia; lista de cards de hábito com ícone da categoria, nome em até 2 linhas, meta e horário, botão de check à direita, barra de progresso, texto de estado e ação "Detalhar". Ao escolher um dia anterior, uma faixa informa o dia em registro e oferece voltar para hoje; num dia futuro, a faixa avisa que ele não pode ser registrado. |
| Complementação ("Detalhar") | Folha inferior sobre a tela Hoje, com puxador, quantidade com botões − e + e campo numérico, prévia da barra, atalhos de quantidade, observação opcional e botões Cancelar e Salvar. |
| Hábitos | Título com a contagem de hábitos e o plano, botão de largura total para novo hábito e cards com ícone, nome, meta, link de edição e etiquetas (dias e horário). |
| Editar hábito | Formulário em uma coluna: nome com contador, categoria em chips, meta (quantidade e unidade), dias da semana em botões circulares e um card de lembrete com interruptor e horário. Rodapé fixo com Salvar; Excluir no topo. |
| Registros | Seletor de período (Semana, Mês, Ano), chips de filtro por hábito, três estatísticas em linha, gráfico de barras empilhadas com legenda e a lista dos últimos dias com etiqueta de estado. |
| Mais | Perfil com avatar e nome, card do plano com uso e acesso à assinatura, grupos em acordeão (conta, seus dados, ajuda) e ação de sair. |
| Assinatura | Card do Premium em destaque, card do plano atual e rodapé fixo com a ação de assinar. O seletor mensal/anual do desenho é exemplo: preço e periodicidade ainda não foram decididos. |
| Acesso | Entrar com logotipo grande no topo; Criar conta, Recuperar senha e Código e nova senha com voltar no topo e formulário em uma coluna. |

## Não desenhado

Para estes itens, siga as regras de produto e o planejamento, sem referência visual: notificações com ações e a preferência de abrir a complementação; uso sem conta (Hoje e Mais sem conta, convite para criar conta, migração dos dados); estados de sincronização; edição rápida e remoção de vários hábitos; arquivados; histórico do hábito; escolha do hábito após o fim do premium; mensagens de limite; estados de carregamento, erro e lista vazia; modo escuro.
