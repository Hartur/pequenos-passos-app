# Notificações e persistência local

Este documento registra os requisitos e as restrições técnicas da funcionalidade descrita em [notificações e registro rápido](../../../docs/produto/notificacoes-e-registro-rapido.md).

## Considerações técnicas para o MVP

A funcionalidade será implementada no aplicativo Android nativo, utilizando Kotlin e Jetpack Compose.

Os principais componentes serão:

- **Agendamento de lembretes:** utilizar os mecanismos de agendamento de trabalho do Android adequados à precisão necessária, respeitando restrições de bateria e execução em segundo plano.
- **Notificações com ações:** disponibilizar as ações de cumprimento, não cumprimento e adiamento.
- **Persistência local:** armazenar registros e estados dos lembretes com Room e SQLite.
- **Navegação contextual:** abrir diretamente o hábito e o registro correspondente quando o usuário optar por adicionar detalhes.
- **Idempotência:** impedir que uma ação repetida gere registros duplicados.
- **Permissões:** tratar a autorização para notificações e explicar ao usuário quando elas estiverem desativadas.

A implementação deverá considerar as restrições do Android para notificações, inicialização após reinicialização do aparelho, adiamento e possíveis limitações de precisão do agendamento. Não se deve prometer pontualidade absoluta em todos os dispositivos.

## Escolhas técnicas

### Agendamento

- **Mecanismo:** `AlarmManager.setAndAllowWhileIdle`, alarme **inexato**, sem a permissão `SCHEDULE_EXACT_ALARM`. O sistema pode atrasar ou agrupar o disparo (Doze, economia de bateria); a interface não promete horário exato. O WorkManager não foi usado: ele não foi feito para disparar em um horário do relógio e o ganho não compensa uma dependência nova. Ele poderá entrar com a sincronização.
- **Um alarme por hábito**, sempre apontando para a próxima ocorrência (`ReminderPlanner.nextTrigger`: horário do lembrete, dias programados, data de início, fuso atual do aparelho). Cada disparo mostra a notificação e agenda o seguinte. O `PendingIntent` é o mesmo para o hábito (`UPDATE_CURRENT`), então reagendar substitui o alarme, nunca o duplica.
- **Quando reagenda:** ao criar, editar, arquivar, reativar, excluir ou ligar/desligar o lembrete (`HabitRepository` avisa um `HabitChangeListener` depois da transação); ao abrir o app; e após `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED` e `MY_PACKAGE_REPLACED` (o sistema apaga os alarmes nesses casos).
- **Horário de verão:** horário inexistente avança para o primeiro instante válido; horário repetido usa a primeira ocorrência.
- **Cancelamento:** hábito inexistente, arquivado ou sem lembrete cancela o alarme, o adiamento e a notificação. Um alarme ou toque antigo sobre hábito excluído não faz nada.

### Notificação e ações

- Canal `habit_reminders` (nome e descrição em português), importância padrão. Uma notificação por hábito (etiqueta = id do hábito), então mostrar de novo substitui a anterior.
- **Cumpri / Não cumpri** têm dois caminhos, escolhidos quando a notificação é montada, conforme a preferência de complementação: ligada, o botão abre o app (`PendingIntent` de activity), que salva e navega para a complementação (o Android 12+ não deixa um receptor abrir telas); desligada, o botão vai para um `BroadcastReceiver` (`goAsync` + corrotina), que só salva. No segundo caminho, se o limite diário já foi atingido, a notificação é trocada por um aviso neutro que abre o registro existente.
- **Adiar:** sem registro; um alarme de adiamento por hábito, de **15 minutos** (`ReminderScheduler.SNOOZE`), que mostra de novo a mesma notificação. Repetir o toque substitui o alarme.

### Idempotência

- O registro criado pela notificação usa um identificador determinístico: `UUID.nameUUIDFromBytes("notification:<hábito>:<data do lembrete>")`. A data é a do lembrete (no fuso do aparelho), não a do toque.
- Se já existe registro com essa chave, nada muda (não sobrescreve um resultado já salvo). Se o limite do dia já foi atingido, nada é criado e o registro existente é aberto (`today/detail/{hábito}/{data}?limit=true`). A criação e a conferência do limite ficam na mesma transação do Room, então toques simultâneos geram um único registro.

### Permissão de notificações

- `POST_NOTIFICATIONS` (API 33+) é pedida no editor do hábito, no momento em que o lembrete é ligado. O lembrete é salvo mesmo se a permissão for negada.
- Quando as notificações estão desativadas (permissão ou configuração do sistema, via `NotificationManagerCompat.areNotificationsEnabled`), o editor e a tela Mais mostram uma explicação neutra com atalho para as configurações de notificações do app. O estado é relido ao voltar para a tela.
