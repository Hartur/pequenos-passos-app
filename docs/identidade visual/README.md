# Identidade visual

Este documento é a referência de cores, tipografia, formas e ícones comuns ao aplicativo Android e à aplicação web. A fonte é o desenho atual das telas, feito com a **paleta sálvia**. Para layout e visual, esse desenho prevalece sobre referências anteriores. Ele não muda escopo, funções nem regras de negócio: conteúdo e estados das telas continuam definidos em [telas e interações](../produto/telas-e-interacoes.md), limites em [planos e limites](../produto/planos-e-limites.md) e etapas no [roadmap](../roadmap.md). Onde o desenho diverge dessas regras, a divergência fica registrada em [Divergências a decidir](#divergências-a-decidir) e não deve ser implementada até ser resolvida.

A disposição de cada plataforma fica na documentação da aplicação: [layout do Android](../../android-app/docs/layout.md) e [especificação da web](../../web-app/docs/especificacao.md#5-layout-responsivo).

## Conteúdo da pasta

| Caminho | O que é | Situação |
|---|---|---|
| [mobile-app-layout/Pequenos Passos — telas (paleta sálvia).html](mobile-app-layout/Pequenos%20Passos%20%E2%80%94%20telas%20%28paleta%20s%C3%A1lvia%29.html) | Exportação autônoma com as 10 telas de celular. | **Vigente.** Abra no navegador para visualizar. |
| [web-app-layout/Pequenos Passos — telas (paleta sálvia) - Web.html](web-app-layout/Pequenos%20Passos%20%E2%80%94%20telas%20%28paleta%20s%C3%A1lvia%29%20-%20Web.html) | Exportação autônoma com as 9 telas web. | **Vigente.** Abra no navegador para visualizar. |
| [mobile-app-layout/telas/](mobile-app-layout/telas/) | Fontes das 10 telas de celular, uma por arquivo `.dc.html`. | **Vigente.** Fonte editável. |
| [web-app-layout/telas/](web-app-layout/telas/) | Fontes das 9 telas web (`Web*.dc.html`). | **Vigente.** Fonte editável. |
| [comum/canvas.json](comum/canvas.json) | Posição das telas no canvas, páginas "Celular" e "Web" e notas do desenho. | **Vigente.** Necessário para reimportar. |
| [comum/_runtime/](comum/_runtime/) | Scripts que fazem as telas funcionarem no navegador. Não fazem parte do desenho. | Apoio. |
| [comum/LEIAME.md](comum/LEIAME.md), [comum/LEIAME-export-celular.md](comum/LEIAME-export-celular.md) | Instruções originais dos pacotes exportados. | Apoio. |
| [paletas e icones/](paletas%20e%20icones/) | Estudo de paletas e conceitos de ícone, com [explicação](paletas%20e%20icones/explica%C3%A7%C3%A3o%20palteas%20e%20icones.md). | **Alternativas**, não adotadas. |
| [V001_backup/](V001_backup/) | Visual anterior ([imagem](V001_backup/Identidade%20Visual%20do%20app.png) e [documento ODT](V001_backup/Identidade%20visual%20do%20Pequenos%20Passos.odt)), com roxo e lavanda. | **Histórico, superado.** Não use como referência. |

### Telas desenhadas

| Tela | Celular (390 × 844) | Web (1280 px de largura) |
|---|---|---|
| Hoje | `Main.dc.html` | `WebHoje.dc.html` |
| Hábitos | `Habitos.dc.html` | `WebHabitos.dc.html` (com o editor ao lado) |
| Editar hábito | `HabitoEditar.dc.html` | Painel dentro de `WebHabitos.dc.html` |
| Registros | `Registros.dc.html` | `WebRegistros.dc.html` |
| Mais / Conta | `Mais.dc.html` | `WebConta.dc.html` |
| Assinatura | `Assinatura.dc.html` | `WebAssinatura.dc.html` |
| Entrar | `Login.dc.html` | `WebLogin.dc.html` |
| Criar conta | `CriarConta.dc.html` | `WebCriarConta.dc.html` |
| Recuperar senha | `RecuperarSenha.dc.html` | `WebRecuperarSenha.dc.html` |
| Código e nova senha | `Token.dc.html` | `WebToken.dc.html` |

Nenhuma tela mostra estados de carregamento, erro de validação, erro de rede ou lista vazia. Os dados das telas são exemplos: Hoje e Hábitos mostram uma pessoa no Premium com 3 hábitos; Mais, Conta e Assinatura mostram uma pessoa no gratuito com 1 hábito. As telas Hoje e Hábitos têm um cenário "textos longos", com nome de pessoa e de hábito extensos, para conferir o corte de textos.

### Visualizar e reimportar

- **Para ver o desenho**, abra os dois HTMLs autônomos. Eles já trazem tudo de que precisam.
- **As fontes** (`telas/*.dc.html`) foram separadas por plataforma neste repositório. Cada tela carrega `./support.js` na própria pasta e aponta para as outras telas pelo nome do arquivo, sem pasta. Por isso elas não abrem corretamente onde estão.
- **Para reimportar o canvas ou abrir as fontes localmente**, monte uma pasta temporária fora do repositório:
  1. Crie uma pasta `project/`.
  2. Copie para ela os 19 arquivos de `mobile-app-layout/telas/` e `web-app-layout/telas/` e o `comum/canvas.json`, sem subpastas.
  3. Para reimportar, compacte `project/` e siga o [LEIAME](comum/LEIAME.md): envie o zip ao Claude e peça um canvas de Design usando cada arquivo no mesmo caminho em `project/`.
  4. Para abrir as fontes no navegador, copie também os arquivos de `comum/_runtime/` para `project/` e sirva a pasta com um servidor local, conforme o [LEIAME da exportação](comum/LEIAME-export-celular.md). Esse caminho não foi testado depois da reorganização.
- Ao alterar o desenho, atualize as fontes, os HTMLs autônomos e este documento juntos.

## Paleta vigente: sálvia

Os valores são os mesmos no celular e na web.

### Base

| Papel | Hex | Uso |
|---|---|---|
| Fundo da página | `#F6F3EC` (creme) | Fundo de todas as telas. Também é o texto sobre o botão principal. |
| Superfície | `#FFFDF8` | Cards, barra de navegação, menu lateral, campos e diálogos. |
| Superfície secundária | `#ECE9DF` | Trilho da barra de progresso, seletores segmentados, etiquetas neutras, nota do plano gratuito e realce ao passar o ponteiro. |
| Borda de card | `#E4E1D6` | Cards e divisórias da navegação. |
| Borda de controle | `#D5D9CC` | Campos, botões secundários e chips desmarcados. |
| Borda inativa | `#C9CDBF` | Check vazio, dia sem registro, dia futuro (tracejada) e interruptor desligado. |
| Véu de modal | `rgba(31,42,34,0.45)` | Atrás da folha inferior e do diálogo. |

### Texto

| Papel | Hex |
|---|---|
| Principal | `#1F2A22` |
| Secundário (legendas e metadados) | `#5E6B60` |
| Etiquetas, legenda e itens do menu | `#3B4A3F` |
| Desabilitado | `#6F776F` |

### Marca e ações

| Papel | Hex | Uso |
|---|---|---|
| Primária escura | `#2F4A3A` | Títulos, links, botão principal, chips selecionados, card do plano e painel da marca nas telas de acesso web. |
| Primária escura, realce | `#1E3226` | Link e botão principal ao passar o ponteiro. |
| Sálvia | `#7A9A7E` | Fundo do ícone do app, contorno de foco (2 px), borda do dia e do card selecionados, pegadas decorativas. |
| Sálvia clara | `#DCE5D8` | Destino ativo da navegação, iniciais do avatar, etiqueta "Completo", mensagens de status, etiqueta do plano gratuito. |
| Terracota | `#C8684A` | Pegada de destaque do ícone e da trilha decorativa. |
| Ação destrutiva | `#A8502F` | Excluir e sair. |

O botão principal usa a primária escura, e não o sálvia, porque o sálvia não tem contraste suficiente com texto claro.

### Estados de registro

| Estado | Cores |
|---|---|
| Completo | `#3F6B4E` (barra, check cheio, bolinha do dia, barra do gráfico, interruptor ligado). Sobre o card escuro: `#9FC2A6`. |
| Parcial | `#D9A441` (mostarda) na barra, borda do check, bolinha do dia e gráfico. Texto `#7A5A12`. Check com fundo `#FBF3DF` e ícone `#B08325`. Texto sobre a bolinha: `#3D2E08`. |
| Sem registro | Fundo transparente ou `#ECE9DF`, borda `#C9CDBF`, ícone `#B7BDB0`. |
| Aviso e realce | Fundo `#F5EAD0` com texto `#5C430B`: faixa "Registrando…", etiquetas "Parcial" e "Melhor valor". |
| Destaque de venda | Botão mostarda `#D9A441` com texto `#2B1F05`. |

Completo é escuro e parcial é claro, para que as duas cores se distingam também pela claridade.

### Categorias

| Categoria | Fundo | Traço | Desenho |
|---|---|---|---|
| Leitura | `#E3EAE0` | `#2F4A3A` | Livro aberto |
| Exercício | `#F4E1D8` | `#A8502F` | Haltere |
| Estudo | `#F5EAD0` | `#7A5A12` | Lápis |
| Outro | — | — | Não desenhado |

## Tipografia

- **Fraunces** (serifada, pesos 500 e 600), com alternativa Georgia: títulos, nome da marca, resumo do dia, título de modais, preço e frase do painel de acesso.
- **DM Sans** (pesos 400, 500 e 700), com alternativa da fonte do sistema: todo o resto.

| Elemento | Celular | Web |
|---|---|---|
| Título da tela (Fraunces 500) | 28 px; 26 px na saudação de Hoje | 34 px; 38 px em Assinatura |
| Título nas telas de acesso | 32 px em Entrar; 28 px nas demais | 32 px; frase do painel da marca 42 px |
| Título de modal | 22 px | 24 px |
| Resumo do dia (Fraunces) | 19 px | 26 px |
| Números das estatísticas (700) | 22 px | 28 px |
| Nome do hábito | 16 px, peso 700, até 2 linhas | igual |
| Corpo e botões | 14 a 16 px; botão principal 16 px peso 500 | igual |
| Rótulo de campo | 14 px peso 500, cor primária escura | igual |
| Metadados | 13 px | igual |
| Rótulo da navegação inferior | 12 px peso 500 | — |

## Formas e espaçamentos

### Raios

| Raio | Uso |
|---|---|
| 24 px | Topo da folha inferior; ícone do app |
| 22 px | Diálogo web |
| 20 px | Painel do editor e cards de plano na web |
| 18 px | Cards de hábito, resumo e gráfico |
| 16 px | Listas agrupadas, caixa de lembrete, estatísticas web |
| 15 px | Indicador do destino ativo |
| 14 px | Botão principal, seletor segmentado, estatísticas no celular |
| 12 px | Campos, botões secundários, quadro do ícone de categoria, faixas de aviso |
| 10 px | Etiquetas |
| Metade da altura | Chips |
| Circular | Avatar, check e bolinhas dos dias |
| 4 px | Barra de progresso e topo das barras do gráfico |

### Medidas

- Botão principal com 52 px de altura; campos com 48 px; check com 44 × 44; quadro de categoria com 44 × 44; barra de progresso com 8 px.
- Alvo de toque mínimo de 44 px em botões e links. Chips de filtro e seletor segmentado têm 40 px.
- Cards com padding de 14 a 18 px no celular e de 16 a 24 px na web. Espaço entre blocos de 16 a 24 px.
- Sem sombras: a separação vem de bordas de 1 px e da diferença entre fundo e superfície. Sem gradientes.

## Ícones

- **Ícone do app:** quadrado com cantos arredondados em sálvia `#7A9A7E`, com duas pegadas: uma creme `#F6F3EC` embaixo à esquerda e uma terracota `#C8684A` em cima à direita, levemente giradas em sentidos opostos. Nas telas de acesso web, uma trilha de 5 pegadas (4 sálvia e a última terracota) acompanha o ícone.
- **Slogan:** "Um passo de cada vez, todos os dias."
- **Ícones de interface:** traço de 1,8 em grade de 24. Navegação: Hoje (sol), Hábitos (lista), Registros (três barras), Mais (três pontos) e Conta na web (pessoa).

## Alternativas não adotadas

O [estudo de paletas e ícones](paletas%20e%20icones/explica%C3%A7%C3%A3o%20palteas%20e%20icones.md) ([imagem](paletas%20e%20icones/pequenos_passos_paletas_e_icones_v2.png), [HTML](paletas%20e%20icones/pequenos_passos_paletas_e_icones_v2.html)) propõe 5 paletas (Terracota e argila, Ardósia e mostarda, Tinta e tomate, Floresta noturna, Barro e céu) e 6 conceitos de ícone (Pegada com check, Pedras no rio, Caminho sinuoso, Broto em 3 estágios, Sol nascendo, Degraus em "P"). A [rodada anterior](paletas%20e%20icones/pequenos_passos_paletas_e_icones.html) tinha 4 paletas e 4 ícones; a "Sálvia + âmbar" dessa rodada **não** é a paleta sálvia vigente.

Essas opções são apenas alternativas. Não substituem a paleta sálvia nem o ícone de pegadas sem uma nova decisão. Princípios do estudo que valem para a paleta vigente: cores de progresso com claridades bem diferentes, botão principal em tom escuro, fundo creme, e nada de roxo, gradientes ou tons padrão de frameworks.

## Pendências de acessibilidade

A meta é WCAG 2.2 nível AA. Contrastes calculados a partir dos hex do desenho:

| Item | Contraste | Situação |
|---|---|---|
| Borda do check vazio `#C9CDBF` sobre `#FFFDF8` | 1,59:1 | Abaixo de 3:1 para elementos que não são texto. |
| Ícone do check vazio `#B7BDB0` sobre `#FFFDF8` | 1,89:1 | Abaixo de 3:1. |
| Barra parcial `#D9A441` sobre o trilho `#ECE9DF` | 1,85:1 | Abaixo de 3:1. |
| Barra parcial `#D9A441` sobre a superfície `#FFFDF8` | 2,21:1 | Abaixo de 3:1. |
| Completo `#3F6B4E` ao lado de parcial `#D9A441` no gráfico empilhado | 2,73:1 | Abaixo de 3:1 entre segmentos vizinhos. |
| Pegada creme sobre o sálvia do ícone | 2,81:1 | Abaixo de 3:1; menos crítico por ser logotipo. |
| Contorno de foco `#7A9A7E` sobre o fundo `#F6F3EC` | 2,81:1 | Abaixo de 3:1. Sobre a superfície `#FFFDF8`, 3,06:1. |
| Ícone do check parcial `#B08325` sobre `#FBF3DF` | 3,1:1 | No limite. |
| Texto secundário `#5E6B60` sobre `#F6F3EC` | 5,06:1 | Atende. |
| Botão principal (`#F6F3EC` sobre `#2F4A3A`) | 8,77:1 | Atende. |

Estados indicados só por cor:

- O check mostra o mesmo ✓ em completo, parcial e sem registro; muda apenas o preenchimento e a cor. O texto ao lado diferencia os estados, mas "sem registro" aparece só como "0 de y".
- Nas bolinhas dos dias, completo e parcial são ambos círculos cheios, diferenciados só por cor. O nome acessível informa o estado, mas visualmente falta uma forma ou ícone.
- Os segmentos do resumo web diferenciam os estados só por cor; o texto ao lado traz apenas a contagem.
- A legenda do gráfico de Registros tem só "Completo" e "Parcial"; falta "Sem registro".

Essas pendências precisam ser resolvidas no desenho ou na implementação antes de considerar a meta atendida.

## Divergências a decidir

O desenho traz textos e elementos que conflitam com as regras de negócio, o escopo do roadmap ou a documentação técnica. Até haver decisão, **prevalecem os documentos de regra e escopo**; o desenho vale apenas para disposição e visual. Nada desta lista deve ser implementado como está no desenho.

### Escopo e funções

- **Lembretes na web:** o editor de hábito diz "Notificação no celular e na web", Hoje web tem o sino e o card "Lembretes de hoje", Conta tem "Notificações e lembretes" e o painel de acesso cita lembretes. O roadmap deixa lembretes na web fora do escopo, e o Android é a única plataforma com lembretes no início.
- **Interface de notificação no Android:** não há desenho da notificação com as ações Cumpri, Não cumpri e Adiar, da preferência de abrir a complementação nem do adiamento, exigidos em [notificações e registro rápido](../produto/notificacoes-e-registro-rapido.md). A folha "Detalhar" é a peça mais próxima da complementação, mas não tem campo de duração.
- **Uso sem conta no Android:** a tela Entrar do celular não oferece usar sem conta, e não há Hoje nem Mais no estado sem conta, nem a migração dos dados locais para a conta.
- **Funções documentadas e não desenhadas:** confirmação de e-mail (Criar conta leva direto a Hoje); mensagens neutras e estados de token inválido ou expirado; edição rápida no card; remover vários; arquivar, reativar e consultar arquivados; histórico de registros do hábito (no desenho, o clique abre a edição); confirmação antes de excluir; mensagem de limite atingido (só há uma nota dizendo que o 2º hábito no gratuito abre Assinatura); contagem de registros do dia no Premium; estados da assinatura (até quando vale, cancelar, desfazer o cancelamento, hábitos guardados); tela de escolha do hábito após o fim do Premium; excluir conta; download do CSV (o desenho mostra só o envio por e-mail); aviso de sem conexão; aviso de item alterado em outro aparelho; estados de carregamento, erro e lista vazia.
- **Campos do hábito:** faltam descrição, data de início, contexto e frequência além dos dias da semana. A duração aparece só como unidade da meta. As categorias são 4 fixas, e "Outro" não tem ícone nem cor.

### Planos e pagamento

- **"Hábitos ilimitados" x até 30:** o desenho diz "Hábitos ilimitados" e "crie quantos hábitos quiser"; [planos e limites](../produto/planos-e-limites.md) define até 30 hábitos ativos no Premium.
- **Benefícios do Premium que já são gratuitos:** o card Premium lista "Lembretes para cada hábito", "Registros por semana, mês e ano" e "Celular e web sincronizados". Pela documentação, o relatório simples e o acesso com a mesma conta no celular e na web existem no gratuito, e lembretes não são diferença de plano.
- **Limite de registros por dia:** o desenho não mostra o limite do gratuito nem o do Premium.
- **Cobrança e cartão x pagamento simulado:** o celular diz "Cobrança pela loja do seu celular" e a web "o pagamento é feito com cartão de crédito". Até a etapa de pagamentos reais, a contratação é simulada, deve avisar que nenhuma cobrança é feita e não pede dados de cartão.
- **Preço e periodicidade:** o desenho mostra "R$ [PREÇO]" mensal e anual, com "Melhor valor" no anual. Preço e periodicidade ainda são hipóteses no [product-spec](../product-spec.md).

### Acesso

- **Código de 6 dígitos x 5 dígitos:** o desenho recupera a senha com um código de 6 dígitos válido por 15 minutos, digitado no app. A documentação define um código de 5 dígitos válido por 30 minutos, que pode ser digitado ou chegar preenchido pelo link do e-mail, tanto na recuperação de senha quanto na confirmação de e-mail.
- **Falta a confirmação de e-mail** após o cadastro (ver acima).

### Registros e estados

- **Falta "não realizado" e "sem registro" como estados distintos:** o desenho tem completo, parcial e sem registro. Na complementação, "Não fiz" fica marcado em cinza e mostra "Não realizado", mas ao salvar o desenho guarda só a quantidade zero, e o card volta a mostrar "Sem registro". A documentação distingue realizado, parcial, não realizado e sem registro.
- **Terminologia:** o desenho usa "Concluído/Completo", "Parcial" e "Sem registro"; a documentação usa "realizado", "registrado" e "cumprido".
- **Dias futuros na tela Hoje:** o desenho os mostra inativos, com texto em `#6F776F`. Pela [documentação](../produto/telas-e-interacoes.md#com-conta), eles podem ser vistos, mas não registrados; como são clicáveis, as telas mantêm a borda tracejada e usam o texto secundário `#5E6B60`, que atende ao contraste.
- **Sequência de dias:** os cards de Hábitos mostram "12 dias seguidos" com ícone de chama. Não há regra de sequência na documentação, que só cita marcos de consistência como possibilidade futura e pede que interrupções não sejam penalizadas.

### Navegação e perfil

- **"Conta" x "Mais":** o 4º destino se chama "Mais" no celular e "Conta" na web; [telas e interações](../produto/telas-e-interacoes.md#navegação-principal) define "Mais" para as duas plataformas.
- **Foto:** o desenho mostra iniciais com botões "Alterar foto"; a documentação de produto prevê foto, mas a API deixa foto fora do contrato atual.

### Visual e plataforma

- **Modo escuro:** está fora das etapas atuais. O estudo de paletas sugere a Floresta noturna como modo escuro da sálvia, mas ela **não** é adotada; não há telas escuras desenhadas. Observação: na Floresta noturna, o completo (`#8DB48E`) é mais claro que o parcial (`#5E5236`), o inverso da regra das demais paletas.
- **Navegação web em larguras menores:** só foi desenhada a largura de 1280 px. As telas usam quebra fluida: abaixo de cerca de 800 px, o menu lateral passa para o topo, sem barra inferior nem trilho com ícones. A especificação web define barra inferior até 599 px e trilho de 600 a 1.239 px. Prevalece a especificação.
- **Componentes:** o desenho usa chips, cards e seletores próprios, sem sombras, e não segue a aparência padrão dos componentes da biblioteca prevista para a web. A adaptação fica na [especificação da web](../../web-app/docs/especificacao.md#6-identidade-visual).
- **Acessibilidade:** ver [Pendências de acessibilidade](#pendências-de-acessibilidade).
