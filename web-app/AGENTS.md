# Pequenos Passos Web — instruções para agentes

Leia primeiro as [instruções gerais do repositório](../AGENTS.md). Este arquivo acrescenta o que é específico da aplicação web. As regras de negócio ficam em [docs/](../docs/) e não devem ser repetidas aqui; a especificação técnica está em [docs/especificacao.md](docs/especificacao.md).

## Papel da aplicação

- Ser, junto com a API, a primeira versão do produto: pessoas com conta acompanham seus hábitos pelo navegador e, quando o aplicativo Android existir, veem os mesmos dados nele.
- Funciona sempre online e consome exclusivamente a [API backend](../backend-api/docs/especificacao.md). Não existe modo sem conta na web.

## Tecnologias e limites

- Angular (versão estável atual) com TypeScript em modo estrito, componentes standalone e signals.
- Angular Router, Reactive Forms tipados, HttpClient e Angular Material com tema próprio da [identidade visual](../docs/identidade%20visual/README.md); a adaptação ao tema está na [especificação](docs/especificacao.md#6-identidade-visual).
- Estado em serviços com signals; não introduza bibliotecas de estado global sem justificativa.
- Gráficos do relatório simples feitos com SVG em componentes próprios; uma biblioteca de gráficos só entra com os relatórios avançados, com justificativa.
- Limites de plano são exibidos pela interface, mas decididos pela API. Trate as recusas da API em vez de duplicar regras.
- Tokens nunca vão para `localStorage` ou `sessionStorage`.
- A contratação do premium usa o pagamento simulado da API e deve informar claramente que nenhuma cobrança é feita. Não integre provedores de pagamento antes da etapa de pagamentos reais do [roadmap](../docs/roadmap.md).
- Não introduza lembretes, escrita offline, backup, importação ou relatórios avançados antes das etapas correspondentes do roadmap.
- Toda tela deve funcionar em celular e desktop, por teclado e com leitor de tela.

## Nomes no código

Pastas, arquivos e identificadores de código são escritos em inglês, como no código existente. Rotas visíveis e textos da interface ficam em português.

## Geração de código com o Angular CLI

Use o Angular CLI para criar o projeto e seus elementos, em vez de criar os arquivos à mão:

| Para | Comando |
|---|---|
| Criar o projeto | `ng new` |
| Componentes | `ng generate component` |
| Diretivas | `ng generate directive` |
| Serviços | `ng generate service` |
| Guardas de rota | `ng generate guard` |
| Interceptadores | `ng generate interceptor` |
| Pipes | `ng generate pipe` |
| Bibliotecas com integração oficial (Angular Material, PWA) | `ng add` |
| Atualizar Angular e dependências oficiais | `ng update` |

- Gere cada elemento dentro da pasta da área correspondente (por exemplo, `ng generate component features/habits/habit-card`), seguindo a organização da [especificação](docs/especificacao.md#4-organização-do-código).
- Execute o CLI pelo projeto (`npx ng ...` ou os scripts do `package.json`), para usar a versão definida no repositório.
- Mantenha os testes gerados pelo CLI e complete-os; não os apague.
- Só crie à mão arquivos que o CLI não gera, como modelos de dados e funções utilitárias.
