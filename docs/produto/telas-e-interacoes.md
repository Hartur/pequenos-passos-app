# Pequenos Passos — telas e interações

Este documento registra as decisões de produto feitas para o protótipo visual. Ele define o conteúdo e os estados das telas, comuns ao aplicativo Android e à aplicação web. A disposição visual de cada plataforma (navegação, tamanhos de tela, gestos) fica na documentação da própria aplicação: [android-app](../../android-app/AGENTS.md) e [especificação da web](../../web-app/docs/especificacao.md). O visual comum (cores, tipografia e ícones) está na [identidade visual](../identidade%20visual/README.md); o desenho das telas não altera o conteúdo e os estados definidos aqui. A especificação de notificações continua sendo a fonte de verdade para lembretes e registro rápido, e [planos e limites](planos-e-limites.md) é a fonte de verdade para quantidades permitidas em cada plano.

## Escopo e estados futuros

Conta e assinatura premium fazem parte da primeira versão (API e web). Até a etapa de pagamentos reais do roadmap, a contratação usa pagamento simulado, e a tela de contratação informa claramente que nenhuma cobrança é feita. Os estados de sincronização chegam com o aplicativo Android.

O estado sem conta existe apenas no aplicativo Android; a aplicação web exige conta. Nesse estado, o aplicativo apresenta um hábito ativo. A tela explica de forma breve que criar uma conta gratuita permite acompanhar o hábito também pela web e em outros aparelhos, e que o premium permite acompanhar mais hábitos. A mensagem não deve sugerir que os dados locais estejam protegidos por sincronização enquanto não houver conta.

## Campos de senha

Todo campo de senha (entrar, cadastro, redefinição, alteração de senha e exclusão de conta) começa oculto e tem um botão para mostrar ou ocultar o que foi digitado. Onde há a nova senha e a sua confirmação, o botão de qualquer um dos dois campos mostra ou oculta os dois ao mesmo tempo; a senha atual, na alteração de senha, tem o próprio botão.

## Recuperar e redefinir senha

Na área de acesso da web, a pessoa pode informar o e-mail para solicitar a recuperação. A confirmação da solicitação é neutra e não informa se existe uma conta para aquele endereço. O e-mail contém um código de 5 números, válido por 30 minutos, e um link que abre diretamente a tela de redefinição com o e-mail e o código preenchidos. Nessa tela, a pessoa informa o e-mail e o código, se ainda não estiverem preenchidos, e confirma a nova senha; após a conclusão, recebe confirmação e pode entrar novamente. Códigos errados, expirados ou já usados recebem orientação para solicitar outro código, sem perder acesso à tela de solicitação. Depois de 5 tentativas erradas, o código deixa de valer.

## Cadastro e confirmação de e-mail

Para criar a conta, a pessoa precisa marcar que leu e aceita a versão vigente dos Termos de Uso e da Política de Privacidade, publicados em `/termos` na web; sem a marcação, a conta não é criada e o campo explica o motivo. O link para os termos abre em outra aba ou no navegador, sem perder o que já foi preenchido. A API recusa o cadastro sem o aceite da versão vigente e guarda a versão aceita e a data do aceite. Quando os termos mudam, a versão muda e as pessoas com conta são avisadas por e-mail antes de a nova versão valer (o envio desse aviso ainda não foi implementado).

Depois de criar a conta, a pessoa recebe uma mensagem com um código de 5 números, válido por 30 minutos, e um link para confirmar o e-mail. A conta só permite entrar após a confirmação. O link abre a tela de confirmação com o e-mail e o código preenchidos; a pessoa também pode abrir essa tela e digitar o código. Após concluir, a pessoa pode ir para a tela de entrada. Códigos errados, expirados ou já usados explicam que a confirmação não foi concluída e permitem pedir um novo código. Depois de 5 tentativas erradas, o código deixa de valer. Cada conta recebe no máximo 5 códigos por hora e 10 por dia; acima disso, a tela mostra a mesma mensagem neutra, mas nenhum código novo é enviado.

As telas exibidas depois de criar a conta e de pedir a recuperação de senha, e as telas em que se digita o código, têm um botão para reenviar o e-mail. O novo e-mail só é enviado depois de um intervalo desde o anterior, que cresce a cada envio: 30 segundos, 1 minuto, 5 minutos e 10 minutos (os seguintes também esperam 10 minutos). Se o último envio tiver mais de 5 horas, o intervalo volta a 30 segundos. A contagem é separada para confirmação de e-mail e recuperação de senha, e inclui o e-mail enviado no cadastro. Um pedido antes da hora não envia nada, mantém o código anterior válido e não reinicia a espera; a tela mostra a mesma mensagem neutra e informa que há um intervalo entre os envios.

## Navegação principal

A navegação principal reúne quatro destinos: **Hoje**, **Hábitos**, **Registros** e **Mais**. Ela destaca o destino atual e preserva o contexto ao trocar de tela. No Android, a navegação é inferior; na web, a forma de navegação depende do tamanho da tela.

## Hoje

A tela Hoje mostra somente os hábitos agendados para o dia em foco, com nome, meta ou duração, horário quando existir e o estado do registro. A tela não interpreta ausência de registro como falha.

### Com conta

- Exibe foto ou avatar, cumprimento e nome da pessoa.
- Mostra a data, o seletor de dia e o resumo dos hábitos concluídos entre os hábitos planejados.
- Lista os hábitos programados para o dia: um no plano gratuito, vários no premium.
- Cada item permite reconhecer a categoria por cor e ícone e informa se está concluído, parcial ou ainda sem registro.
- No premium, quando o hábito admite mais de um registro por dia, o item mostra quantos registros já foram feitos no dia.
- O seletor de dia permite ver dias e semanas futuros, com os hábitos programados, mas não permite registrar neles: as ações dos hábitos ficam desabilitadas e a tela avisa que dias futuros não podem ser registrados.
- Desmarcar um hábito concluído exclui o registro, sem gravar um resultado negativo.
- "Não fiz" registra o hábito como não realizado, estado distinto de sem registro e apresentado sem tom de culpa.
- No premium, com vários registros no dia, o item mostra o mais recente, e as ações da tela alteram esse registro.
- Ao detalhar um registro, a tela pergunta quanto foi feito uma única vez, na unidade da meta do hábito (minutos, páginas etc.); não há campo separado de duração. Com meta, o percentual concluído é calculado pela quantidade informada.
- As opções "Não fiz", "Parcial" e "Completa" acompanham a quantidade: fica marcada a que corresponde ao valor, "Não fiz" em cinza (zero), "Parcial" em amarelo (abaixo de 100% da meta) e "Completa" em verde (100% ou mais). Escolher uma opção preenche a quantidade correspondente: zero, metade da meta ou a meta. Sem meta, a opção escolhida define o resultado.

### Sem conta

- Não exibe foto, cumprimento ou nome de perfil.
- Exibe somente o hábito ativo permitido nesse estado.
- Mostra um convite curto para criar uma conta e acompanhar o hábito em qualquer lugar. O convite não interrompe o registro do hábito já existente.

## Hábitos

A tela Hábitos lista os hábitos cadastrados e oferece adicionar, editar e iniciar a remoção de vários itens. Quando o limite de hábitos ativos do plano for atingido, a ação de adicionar explica o limite de forma neutra, em vez de simplesmente desaparecer. Hábitos arquivados pela própria pessoa ficam acessíveis para consulta, separados dos ativos. Hábitos ocultados pelo fim do premium não aparecem nesta tela nem em nenhuma outra, conforme [planos e limites](planos-e-limites.md#cancelar-ou-deixar-expirar-o-premium).

Ao clicar em um hábito, a pessoa pode consultar seus detalhes e o histórico dos registros associados, inclusive os registros de hábitos arquivados. Cada registro apresenta a data, o status e as informações complementares que foram anotadas durante a execução, como quantidade realizada, duração e observação, quando disponíveis. A ausência de um desses dados não deve ser apresentada como erro nem como ausência do registro.

## Escolha do hábito após o fim do premium

Quando o período pago termina após um cancelamento, a pessoa vê esta tela antes de qualquer outra e só segue depois de escolher.

- Lista os hábitos que eram ativos no premium, com nome, categoria e último registro, para ajudar na escolha.
- Permite selecionar um único hábito e pede confirmação, explicando que a escolha não poderá ser trocada enquanto a conta estiver no gratuito.
- Informa, sem tom de pressão ou culpa, que os demais hábitos deixarão de aparecer, ficarão guardados por 3 meses e serão removidos depois disso, a menos que a pessoa assine novamente.
- Oferece assinar novamente e solicitar os dados pela LGPD.

### Edição rápida no card

Cada card mostra e permite ajustar rapidamente:

- dias da semana em que o hábito deve ser realizado;
- duração ou meta de tempo;
- ação de editar os detalhes;
- ação de remover o hábito.

### Remoção de vários hábitos

Ao selecionar **Remover vários**, os cards passam para o modo compacto e escondem os controles de edição rápida. A seleção ocorre ao tocar ou clicar no próprio card, sem checkbox ou radio button.

- Um item selecionado recebe fundo cinza claro e o seu nome fica riscado.
- A tela informa a quantidade de itens selecionados e mantém uma ação para cancelar o modo.
- Enquanto não houver seleção, não há ação de exclusão disponível.
- Ao selecionar pelo menos um item, aparece uma ação flutuante **Excluir _n_ hábitos**. A exclusão efetiva deve pedir confirmação antes de remover dados.

## Registros

A tela Registros oferece um gráfico em períodos semanais, mensais ou anuais. A visão semanal é o estado inicial.

Os gráficos mostram a frequência de registros por hábito e mantêm uma legenda distinguindo registrado, parcialmente realizado, não realizado e sem registro. Dias sem registro não podem ser incluídos em contagens de falha nem receber linguagem punitiva.

O relatório simples mostra, para todos os hábitos ativos ou um só, as conclusões completas, as parciais e a taxa de conclusão do período. Hábitos arquivados não entram.

- Cada dia de um hábito entra na conta quando estava programado (a partir da data de início, nos dias da semana configurados atualmente) ou quando tem registro. Dias futuros não entram.
- Com vários registros no mesmo dia, vale o mais recente, como em Hoje.
- A taxa de conclusão é a quantidade de dias completos dividida pela quantidade de dias considerados, incluindo o dia atual; parciais não somam. Sem dias considerados, não há taxa. *Proposta a confirmar: incluir ou não no cálculo os dias programados sem registro.*

Esse acompanhamento por dia é o relatório simples, disponível em todos os planos. Relatórios avançados, quando existirem, aparecem nesta tela apenas para o premium.

## Mais

A tela Mais agrupa preferências de perfil e informações do plano:

- perfil: alterar nome, senha e foto;
- assinatura: informar se está ativa, até quando vale ou se a pessoa está no plano gratuito; assinar e cancelar o premium; após o fim do premium, informar quantos hábitos estão guardados e até quando, sem listá-los;
- sincronização (somente Android): informar o estado atual, como sincronizado, pendente, indisponível ou sem conta;
- backup: gerar e importar backup, disponível no premium;
- meus dados: solicitar os dados pela LGPD em CSV, disponível para qualquer conta;
- conta: sair da conta e excluir a conta com todos os dados.

Sem conta, a tela explica que os dados permanecem somente no aparelho e oferece criar uma conta ou entrar em uma existente. Estados de assinatura e sincronização precisam representar o estado real do serviço quando forem implementados.
