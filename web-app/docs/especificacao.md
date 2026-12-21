# Pequenos Passos Web — especificação técnica

Este documento define o escopo e as decisões técnicas da aplicação web. As regras de negócio estão em [docs/](../../docs/), principalmente em [telas e interações](../../docs/produto/telas-e-interacoes.md), [planos e limites](../../docs/produto/planos-e-limites.md) e [notificações e registro rápido](../../docs/produto/notificacoes-e-registro-rapido.md) (regras de registro e complementação). A implementação começa na etapa 6 do [roadmap](../../docs/roadmap.md), junto com a API: a web é a primeira interface do produto.

Itens marcados como *proposta* são decisões iniciais a confirmar na preparação técnica.

## 1. Objetivo

Permitir que uma pessoa com conta, gratuita ou premium, acompanhe seus hábitos de qualquer computador ou celular com navegador. Quando o aplicativo Android existir, a web mostrará e alterará os mesmos dados registrados nele.

Características:

- **Exige conta.** O modo sem conta existe apenas no Android.
- **Sempre online.** A fonte dos dados é a [API backend](../../backend-api/docs/especificacao.md); a web não guarda dados de hábitos no navegador.
- **Mesmas regras.** Conteúdo e estados das telas seguem [telas e interações](../../docs/produto/telas-e-interacoes.md); a web adapta apenas a disposição visual.

## 2. Escopo da primeira versão (etapa 7)

| Área | Incluído |
|---|---|
| Acesso | Cadastro, login, confirmação de e-mail, recuperação de senha, sair da conta |
| Hoje | Hábitos do dia em foco, seletor de dia, resumo, registro com um clique, complementação opcional (quantidade na unidade do hábito e observação; as opções Não fiz, Parcial e Completa acompanham a quantidade informada), registro parcial quando o hábito admitir, contagem de registros do dia no premium |
| Hábitos | Listar, criar, editar, edição rápida no card (dias e duração), remover vários com confirmação, arquivar, reativar e consultar arquivados |
| Registros | Relatório simples semanal, mensal e anual, com a legenda registrado, parcial e sem registro |
| Assinatura | Assinar o premium com pagamento simulado, ver até quando vale, cancelar e desfazer o cancelamento; após o fim do premium, informar quantos hábitos estão guardados e até quando |
| Escolha do hábito | Tela obrigatória de escolha de 1 hábito após o fim do premium, conforme [telas e interações](../../docs/produto/telas-e-interacoes.md#escolha-do-hábito-após-o-fim-do-premium) |
| Mais | Perfil (nome, senha, foto), plano atual com limites e uso, solicitação e download dos dados pela LGPD (CSV), excluir conta |
| Limites | Mensagens neutras quando um limite do plano for atingido, a partir das respostas da API |

Etapa 11: gerar e baixar o backup criptografado, enviar um backup para importação e relatórios avançados.

Fora das etapas 7 e 11:

- Lembretes e notificações no navegador.
- Uso offline com registro sem conexão.
- Pagamentos reais (etapa 13).
- Modo escuro e outros idiomas além do português do Brasil.

### Contratação com pagamento simulado

- A tela de contratação mostra, antes da confirmação, um aviso claro de que o pagamento é simulado e nenhuma cobrança é feita.
- A tela não pede dados de cartão nem outros dados de pagamento.
- Ao confirmar, a API aprova a assinatura e a web atualiza o plano e os limites sem recarregar a página.
- A tela de contratação fica isolada em um componente próprio, para ser trocada pelo fluxo do provedor real na etapa 13.

## 3. Escolha da tecnologia

### Critérios

1. **Curva de aprendizado** para quem vai desenvolver, que tem pouca experiência com frontend, mas já usou Angular.
2. **Menos decisões e dependências:** o produto pede poucas bibliotecas e soluções padronizadas (diretriz geral do repositório).
3. **Adequação às telas:** formulários com validação, listas com edição rápida, seleção múltipla, gráficos simples, rotas protegidas por login.
4. **Integração com a API Spring Boot:** autenticação com renovação de sessão, tratamento de erros padronizado, contrato OpenAPI.
5. **Manutenção a longo prazo:** suporte, documentação em português e inglês, atualizações previsíveis.

### Comparação

| Opção | A favor | Contra | Decisão |
|---|---|---|---|
| **Angular** | Já conhecido pelo desenvolvedor. Roteamento, formulários, HTTP, testes, internacionalização e PWA são oficiais do framework. Estrutura com serviços e injeção de dependência parecida com Spring. TypeScript estrito por padrão. Calendário de versões previsível com períodos de suporte. | Mais conceitos iniciais que React ou Vue; pacote inicial um pouco maior. | **Escolhida** |
| React (com Vite) | Maior ecossistema e comunidade. | É uma biblioteca de interface: rotas, formulários, chamadas HTTP e estrutura exigem escolher bibliotecas de terceiros, o que pesa para quem tem pouca experiência. Sem experiência prévia da equipe. | Descartada |
| Vue | Curva de entrada suave e boa documentação. | Ecossistema e mercado menores que os do Angular e do React; sem experiência prévia da equipe. | Descartada |
| Kotlin com Compose Multiplatform para web | Compartilharia linguagem e parte do código com o Android. | O alvo web é bem menos maduro que o Android, com ecossistema, acessibilidade e indexação mais limitados; aumentaria o risco da primeira versão. | Descartada; pode ser reavaliada no futuro |
| Páginas renderizadas pelo servidor (Spring com Thymeleaf) | Menos um projeto e menos uma tecnologia. | Interações como edição rápida, seleção múltipla e gráficos ficam mais trabalhosas; mistura interface com a API; dificulta transformar a web em PWA depois. | Descartada |

### Pilha escolhida

| Item | Escolha | Motivo |
|---|---|---|
| Framework | Angular, versão estável atual, com componentes standalone e signals | Forma recomendada atualmente pelo próprio Angular; menos código de configuração. |
| Linguagem | TypeScript em modo estrito | Erros de tipo detectados antes da execução. |
| Rotas | Angular Router, com carregamento sob demanda por área e guardas de autenticação | Oficial do framework. |
| Formulários | Reactive Forms tipados | Validação de cadastro de hábito, perfil e complementação. |
| HTTP | HttpClient com interceptadores para autenticação, renovação de sessão e erros | Oficial do framework; centraliza o tratamento das respostas da API. |
| Componentes | Angular Material (Material 3) e CDK, com tema próprio | Componentes acessíveis (diálogos, menus, seletores de data, campos) sem construir do zero; o tema aplica a identidade visual. |
| Fontes | Fraunces e DM Sans pelos pacotes `@fontsource-variable/fraunces` e `@fontsource-variable/dm-sans` (licença OFL-1.1) | Os arquivos são servidos pela própria aplicação, sem requisições a terceiros, o que preserva a privacidade e permite a CSP restritiva. |
| Gráficos | SVG em componentes próprios | O relatório simples tem barras por dia; não justifica uma biblioteca. Uma biblioteca será avaliada com os relatórios avançados. |
| Estado | Serviços por área com signals | A aplicação é pequena; uma biblioteca de estado global seria complexidade desnecessária. |
| Cliente da API | Tipos e serviços gerados a partir do OpenAPI da API | *Proposta.* Evita divergência entre web e API. Alternativa: tipos escritos à mão, aceitável no início. |
| Testes unitários | Executor padrão do Angular CLI | Sem configuração extra. |
| Testes de ponta a ponta | Playwright | Testa os fluxos principais em navegadores reais e em tamanho de celular. |
| Qualidade | angular-eslint e Prettier | Padrão de código verificado automaticamente. |
| Ambiente | Node.js LTS e npm | Padrão do Angular CLI. |
| PWA | Service worker do Angular | *Proposta.* Permite instalar a web no celular ou computador e carregar a interface mais rápido. Não guarda dados de hábitos nem permite registrar sem conexão. Pode ficar para depois da primeira versão. |

## 4. Organização do código

```
web-app/
  src/app/
    core/
      auth/      autenticação, guardas e interceptador
      api/       modelos da API
    features/
      auth/          cadastro, confirmação de e-mail, login e recuperação de senha
      today/         Hoje
      habits/        Hábitos
      records/       Registros
      subscription/  assinatura e escolha do hábito
      more/          perfil, meus dados (LGPD), excluir conta
      feature-api.service.ts  cliente da API
    shared/      componentes visuais reutilizáveis
```

Cada área tem seus componentes. As rotas ficam em `app.routes.ts` e as chamadas à API em `features/feature-api.service.ts`. Componentes só exibem e capturam interação; a preparação dos dados deve ficar em serviços. Regras de negócio permanecem na API.

## 5. Layout responsivo

| Largura da janela | Navegação | Disposição |
|---|---|---|
| Até 599 px | Barra inferior com Hoje, Hábitos, Registros e Mais | Uma coluna, como no Android |
| 600 a 1.239 px | Trilho lateral com ícones e rótulos | Uma coluna mais larga |
| A partir de 1.240 px | Menu lateral fixo | Conteúdo principal com painel complementar (por exemplo, Hoje com o resumo do dia selecionado ao lado) |

Os intervalos seguem as classes de tamanho do Material 3 e são detectados com o `BreakpointObserver` do CDK.

### Referência do desenho

As [telas web](../../docs/identidade%20visual/web-app-layout/) foram desenhadas apenas na largura de 1.280 px, que corresponde à última faixa da tabela. Nela, o desenho define:

- **Menu lateral:** cerca de 240 px, com o logotipo e o nome do produto no topo, os quatro destinos com ícone e rótulo (o destino atual com fundo em destaque) e, no rodapé, as iniciais, o nome e o plano da pessoa.
- **Conteúdo:** largura máxima de 1.040 px (880 px em Assinatura), com margens de 32/40/48 px e 24 px entre blocos.
- **Painéis por tela:**
  - Hoje: semana em uma grade de 7 colunas no topo; abaixo, os hábitos do dia e, ao lado, o painel complementar com o resumo do dia selecionado.
  - Hábitos: a lista à esquerda e, ao editar ou criar, o editor em um painel à direita, em vez de uma tela separada. O que acontece ao clicar em um hábito (detalhes e histórico) segue [telas e interações](../../docs/produto/telas-e-interacoes.md#hábitos).
  - Registros: filtros e seletor de período na mesma linha, estatísticas em grade, gráfico e, ao lado, a lista dos últimos dias.
  - Conta: perfil e plano à esquerda; segurança, dados e ajuda à direita.
  - Assinatura: os cards dos planos lado a lado.
- **Complementação ("Detalhar"):** diálogo centralizado sobre a tela Hoje, com largura máxima de 460 px e botão de fechar.
- **Acesso** (entrar, criar conta, recuperar senha): painel da marca à esquerda e formulário à direita, com largura máxima de 400 px.

Quando falta espaço, os painéis lado a lado passam para uma coluna. A barra inferior até 599 px, o trilho de 600 a 1.239 px e os próprios cortes **não foram desenhados**: para essas faixas vale a tabela acima. O desenho usa quebra fluida e leva o menu lateral para o topo em telas estreitas, o que diverge desta especificação; a divergência está registrada na [identidade visual](../../docs/identidade%20visual/README.md#divergências-a-decidir). Elementos do desenho fora do escopo da etapa (lembretes, textos de cobrança e cartão, sequência de dias) não são implementados; os demais pontos em aberto, como foto e o nome do 4º destino, seguem as divergências registradas.

## 6. Identidade visual

Siga a [identidade visual](../../docs/identidade%20visual/README.md) do produto, que define a paleta sálvia, a tipografia, os raios, os espaçamentos e os ícones. Na web:

- As cores, a tipografia e os raios ficam definidos uma única vez no tema do Angular Material e em variáveis CSS, nunca repetidos nos componentes.
- O tema do Material 3 é gerado a partir da paleta sálvia: primária escura `#2F4A3A` para ações principais, fundo creme e superfícies conforme a identidade visual. Os estados completo, parcial e sem registro usam as cores próprias da identidade visual, e não as cores padrão do tema.
- O contorno de foco usa a primária escura no lugar do sálvia do desenho, que não atinge o contraste de 3:1 sobre o creme.
- O desenho não usa sombras nem gradientes. Desative a elevação dos componentes do Material e separe as áreas com bordas de 1 px.
- Chips, cards de hábito, seletor de dia e barra de progresso têm aparência própria no desenho. Use os componentes do Material quando eles puderem ser ajustados pelo tema e por tokens; crie componentes próprios em `shared/` só quando o ajuste não for suficiente.
- As fontes Fraunces e DM Sans são carregadas pela própria aplicação, com as alternativas indicadas na identidade visual.
- Os textos da interface seguem [telas e interações](../../docs/produto/telas-e-interacoes.md) e esta especificação, e não os textos de exemplo do desenho.

## 7. Comportamentos técnicos

### Autenticação

- O access token fica apenas em memória. A sessão é renovada pelo cookie `HttpOnly` emitido pela API, conforme a [especificação da API](../../backend-api/docs/especificacao.md#4-autenticação-e-conta).
- Ao receber `401`, o interceptador tenta renovar a sessão uma vez e repete a requisição. Se não conseguir, leva ao login e volta para a mesma página depois.
- Rotas internas são protegidas por guardas; rotas de acesso redirecionam quem já está logado.
- Após o cadastro, a área de acesso informa que foi enviado um código de 5 números para confirmação de e-mail. A rota de confirmação lê `email` e `code` da query string, quando vierem pelo link, e também permite digitar o e-mail e o código; o campo do código aceita apenas 5 dígitos (`inputmode="numeric"`, `autocomplete="one-time-code"`). A tela envia e-mail e código à API e oferece reenviar o código (`POST /auth/email-confirmations`). O mesmo botão de reenvio aparece após o cadastro, após o pedido de recuperação e na tela de redefinição (`POST /auth/password-resets`); o intervalo entre envios é aplicado só pela API, e a interface não faz contagem regressiva. Códigos não são persistidos em armazenamento do navegador nem exibidos em logs. A recuperação de senha segue o mesmo padrão: a tela de redefinição recebe e-mail e código pelo link ou digitados e, após definir uma nova senha, a pessoa retorna ao login.
- Enquanto a escolha do hábito estiver pendente, um guarda leva qualquer rota de hábitos e registros para a tela de escolha. A resposta `409` com `code` `ACTIVE_HABIT_CHOICE_REQUIRED` também leva a essa tela, cobrindo a mudança de plano com a página já aberta. Mais e Assinatura ficam fora desse guarda, para que a pessoa possa assinar novamente, pedir os dados e sair; essas telas não consultam hábitos nem registros.

### Dados e concorrência

- Ao voltar para a aba ou recuperar a conexão, a tela recarrega os dados, porque outra aba ou, futuramente, o Android pode ter alterado algo.
- Novos registros recebem identificador UUID gerado no navegador (`crypto.randomUUID()`). Cliques repetidos resultam no mesmo registro.
- Resposta `409` por versão desatualizada: a tela recarrega o item e informa que ele foi alterado em outro aparelho.
- Resposta `409` por limite de plano: a tela mostra a mensagem neutra correspondente, conforme [planos e limites](../../docs/produto/planos-e-limites.md#3-como-os-limites-são-contados).
- Sem conexão: um aviso discreto informa que é preciso estar online para registrar; nada é registrado localmente.

### Datas

A data de um registro é o dia local do navegador. A web envia a data local e o fuso horário à API. As datas são exibidas com o formato `pt-BR`.

### Acessibilidade

- Meta: WCAG 2.2 nível AA.
- Estados nunca são indicados apenas por cor: concluído, parcial e sem registro também têm ícone e texto.
- No modo **Remover vários**, cada card é um botão que pode ser selecionado por teclado (Enter ou Espaço) e informa seu estado de seleção a leitores de tela.
- Respeitar a preferência do sistema por menos animações.

### Segurança

- Política de segurança de conteúdo (CSP) restritiva no servidor que entrega a aplicação.
- Não contornar a sanitização do Angular para inserir HTML.
- Web e API sob o mesmo domínio principal (por exemplo, `app.` e `api.` do mesmo domínio), para que o cookie de sessão com `SameSite=Strict` funcione.

## 8. Publicação

O resultado do build é um conjunto de arquivos estáticos, publicado em hospedagem estática ou CDN, com HTTPS e redirecionamento de rotas para `index.html`. O provedor ainda não está definido e deve ser escolhido junto com o da API.

## 9. Testes

- Testes unitários dos serviços de cada área e dos componentes com lógica de exibição (estados do card, legenda, gráficos).
- Testes de ponta a ponta com Playwright para cadastro, login, criação de hábito, registro, complementação, remoção de vários, mensagens de limite, contratação e cancelamento do premium simulado, escolha do hábito ativo e solicitação de dados pela LGPD, em tamanho de desktop e de celular.
- Verificação automática de acessibilidade nos testes de ponta a ponta.

## 10. Pontos abertos

- Incluir ou não o PWA na primeira versão.
- Gerar o cliente da API a partir do OpenAPI ou escrever os tipos à mão.
- Provedor de hospedagem e domínio.
- Lembretes na web (notificações do navegador), avaliados após a primeira versão.
