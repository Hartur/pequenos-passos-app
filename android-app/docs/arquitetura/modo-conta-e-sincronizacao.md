# Modo com conta e sincronização

Este documento registra as restrições técnicas do aplicativo Android quando a pessoa usa uma conta. As regras de negócio de conta, limites e transições estão em [planos e limites](../../../docs/produto/planos-e-limites.md); o contrato do servidor está na [especificação da API](../../../backend-api/docs/especificacao.md).

Este documento se aplica à versão inicial do Android (etapa 10 do [roadmap](../../../docs/roadmap.md)), que já nasce com os modos sem conta e com conta. Quando ela for desenvolvida, a API e a web já estarão em uso.

## Princípios

- **Offline primeiro:** toda ação é gravada no Room imediatamente. A interface lê sempre do banco local; a rede nunca bloqueia um registro.
- **Servidor como fonte de verdade da conta:** o aparelho guarda uma cópia; quando houver divergência, prevalece o que o servidor aceitou.
- **Nada se perde em silêncio:** se o servidor recusar uma alteração, o aplicativo mantém o dado local e explica o que aconteceu.

## Bancos por modo

Cada modo tem o seu arquivo Room: `pequenos-passos.db` (sem conta) e `account-<accountId>.db` (conta). O `AppContainer` expõe o escopo do modo atual; trocar de modo recria os repositórios, reinicia a navegação e reagenda os lembretes a partir do banco ativo. Ações de notificações antigas sem hábito correspondente são ignoradas. Sair da conta apaga o arquivo da conta; recusar a migração preserva o banco sem conta. A migração copia hábitos e registros (mesmos UUIDs, `declaredAt`, fuso e origem) para o banco da conta como `PENDING`, numa transação; só depois esvazia o banco sem conta. Se o aplicativo fechar entre as duas etapas, a repetição ignora o que já está na conta e conclui a limpeza. As regras de produto estão em [planos e limites](../../../docs/produto/planos-e-limites.md#4-transições-entre-planos).

## Identificadores

Hábitos e registros recebem um identificador UUID gerado no próprio aparelho no momento da criação, inclusive no modo sem conta. Isso permite enviar dados criados offline, repetir envios sem duplicar e migrar os dados do modo sem conta para a conta.

## Estado local de sincronização

Por entidade, no banco da conta:

- `version`: revisão local, sobe a cada edição. `serverVersion` (anulável): última versão aceita pelo servidor; nula significa nunca aceita.
- `syncState`: `LOCAL_ONLY` (sem conta), `PENDING`, `SYNCED` e `BLOCKED` (recusada pelo servidor, com pendência aberta; fica fora do envio até a pessoa agir).
- `deletedAt`: excluir marca a linha e a deixa `PENDING`; ela some depois que o servidor confirma. Entidade nunca aceita (`serverVersion` nula) é excluída fisicamente, sem envio. Recriar um identificador cuja linha é uma exclusão pendente (o do registro rápido é determinístico) reaproveita a linha, limpa `deletedAt` e mantém `serverVersion` como base. No banco sem conta a exclusão é física. As consultas ignoram `deletedAt`.
- Tabelas `sync_meta` (marcador, plano e limites em cache, estado da conta) e `sync_issue` (pendências: tipo, identificador, conteúdo local em JSON, motivo, `code` e data).

## Rede, sessão e bibliotecas

- OkHttp (com `Authenticator` para renovar o token) e kotlinx.serialization, sem Retrofit; WorkManager para o envio. Justificativa: ~20 chamadas não pedem mais camadas, JSON sem reflexão combina com R8 e o WorkManager já resolve rede, novas tentativas e sobrevivência ao processo.
- URL base por tipo de build: `debug` usa `http://10.0.2.2:8080/api/v1/`, com texto claro liberado só para `10.0.2.2` e `localhost` em `network_security_config` de debug; `release` usa HTTPS.
- Autenticação no Android: `clientType` `ANDROID`, tokens no corpo das respostas, refresh com `{ refreshToken }` no corpo (o refresh é rotativo: roda um por vez). Refresh recusado significa sessão expirada.

## Envio de alterações

- Cada alteração local de conta fica `PENDING` até a API confirmar.
- O envio usa WorkManager (trabalho único `sync`) com restrição de rede, novas tentativas e espera crescente entre elas.
- Os itens vão em lote de até 200, em ordem que libera vagas de ativos antes de ocupá-las (exclusões de registros, exclusões de hábitos, hábitos com os arquivamentos primeiro, registros; a ordem do [contrato](../../../backend-api/docs/especificacao.md#13-sincronização) é só recomendada), com o `source` local mantido (`NOTIFICATION` é enviado como `NOTIFICATION`) e o horário de declaração do aparelho. Reenvios são idempotentes pela API.
- Resultado por item: `APPLIED` grava `serverVersion` e marca `SYNCED` só se a `version` local não mudou desde a leitura (senão continua `PENDING`); exclusões confirmadas são apagadas. `CONFLICT` adota a cópia atual e guarda a versão local em `sync_issue`. `REFUSED` por limite, arquivamento ou validação deixa a linha `BLOCKED` com pendência (o dado local continua visível como "não sincronizado"). `REFUSED` `ACTIVE_HABIT_CHOICE_REQUIRED` mantém `PENDING` e leva à tela de escolha. `GONE` abre pendência com o conteúdo local e tira a linha da tela.
- Gatilhos: ao abrir o aplicativo, a cada gravação local no modo conta (trabalho único com `KEEP`, que repete o envio enquanto houver `PENDING` novos) e periodicamente a cada 6 horas com rede, respeitando as restrições de bateria. Os 6 horas são um valor inicial.
- A tela Mais mostra o estado da sincronização (sincronizado, pendente com a quantidade, indisponível, sessão expirada), a última sincronização, "Sincronizar agora" e a lista de pendências, conforme [telas e interações](../../../docs/produto/telas-e-interacoes.md).

## Recebimento de alterações

- O aplicativo pede à API apenas o que mudou desde o último marcador (opaco) devolvido por ela, página a página até `hasMore` ser falso. O marcador e as alterações de cada página são gravados na mesma transação.
- Linha local `PENDING` não é sobrescrita (o envio a resolve); alteração com versão menor ou igual à `serverVersion` local é ignorada; as demais são gravadas como `SYNCED`, preservando os campos de lembrete (lembretes são do aparelho e não vão para a conta nem são apagados pela sincronização). O fuso do registro recebido é o da conta.
- Marcações de remoção chegam para que o aparelho apague a cópia local; pendências dos registros apagados vão antes para `sync_issue`. Isso inclui os hábitos ocultados no fim do premium, que devem sumir do aparelho assim que a pessoa escolher o hábito que segue, conforme [planos e limites](../../../docs/produto/planos-e-limites.md#cancelar-ou-deixar-expirar-o-premium). Enquanto a escolha estiver pendente, o aplicativo mostra a tela de escolha e não aceita novos registros, inclusive pelas ações da notificação; registros offline pendentes de hábitos que forem ocultados são mostrados à pessoa antes de serem descartados.
- Todo hábito recebido (alterado, arquivado, removido ou ocultado) avisa o `HabitChangeListener`, para reagendar ou cancelar lembretes.
- `resetRequired`: apagar as linhas `SYNCED`, manter as `PENDING` e ler tudo sem marcador.
- Plano e limites vêm de `account` na resposta e de `/me/plan`, em cache; sem rede vale o último plano conhecido e o servidor decide.

## Conflitos e recusas

*Decidido em 18/12 (D1), a revisar.*

- **Mesma entidade alterada no Android e na web:** prevalece a última alteração aceita pelo servidor, detectada pela `version` da entidade. O aparelho adota a cópia do servidor e guarda a sua versão em `sync_issue`, com "Usar a minha versão" (reaplica o conteúdo local sobre a cópia atual como `PENDING`) ou "Manter a atual" (descarta).
- **Limite de plano recusado pelo servidor:** por exemplo, um registro feito offline no Android e outro feito na web para o mesmo hábito e o mesmo dia no plano gratuito. O registro local não é apagado: a pendência oferece "Juntar ao registro do dia" (aplica resultado, quantidade e observação ao registro mais recente da conta no dia, sem consumir limite) ou "Descartar". Para reativação recusada por limite de ativos: "Manter arquivado" ou "Tentar de novo" depois de arquivar outro.
- **Hábito arquivado, excluído ou ocultado em outro lugar:** registros pendentes para ele são mostrados à pessoa, com "Descartar", antes de serem removidos. Registros declarados antes do arquivamento são aceitos.
- Na versão atual, cada pendência só pode ser dispensada ("Dispensar" apaga o aviso e não altera o item nem a cópia da conta); as ações acima ficam para uma etapa futura.
- Os textos das pendências são neutros, sem culpa, e explicam em uma frase o que aconteceu.

## Autenticação no aparelho

- Os tokens da API ficam cifrados com uma chave AES-256-GCM do Android Keystore (sem autenticação do usuário), em `noBackupFilesDir`, fora do banco (que é por modo). A cifra fica atrás da interface `TokenCipher`, com implementação falsa nos testes (o Robolectric não tem Keystore). Nunca em texto puro ou em logs.
- Ao sair da conta, o aplicativo segue a regra de [planos e limites](../../../docs/produto/planos-e-limites.md#sair-da-conta-no-aplicativo-android): avisa quantas alterações a conta ainda não tem (pendentes e recusadas), revoga o refresh, apaga os tokens e o banco da conta, cancela o WorkManager e volta ao modo sem conta. Excluir a conta (`DELETE /me`, com senha) faz a mesma limpeza.
- **Meus dados (LGPD):** a solicitação (`/me/data-requests`) é feita em Mais (modo conta) ou na tela de escolha do hábito. A API não lista pedidos anteriores, então a última solicitação (id, estado e validade, sem dados pessoais) fica em um arquivo por conta em `noBackupFilesDir`, apagado ao sair ou excluir a conta. O arquivo é um ZIP de CSVs, baixado só depois de a pessoa escolher o destino no seletor de arquivos do sistema (`CreateDocument`, sem permissão de armazenamento) e gravado em partes; falha no meio apaga o destino.
- A sessão expirada não impede registrar offline; o aplicativo mostra "Entre novamente para sincronizar" em Mais. Entrar de novo só é aceito na mesma conta; para trocar de conta, é preciso sair. Os tokens novos só são guardados depois de conferir (`GET /me`) que são da conta do aparelho; se forem de outra, são revogados, nada é guardado e a pessoa recebe uma explicação.

## Datas e fuso horário

A data de um registro é o dia local do usuário em que a atividade ocorreu. O aplicativo envia a data local e o fuso horário, além do horário da declaração no aparelho, para que a API conte os limites diários corretamente.
