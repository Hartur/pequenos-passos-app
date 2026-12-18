package app.pequenos.passos.android.domain.model

/** Mesmos valores de `HabitFrequency` da API. */
enum class HabitFrequency { DAILY, SELECTED_DAYS }

/** Mesmos valores de `HabitLogStatus` da API. */
enum class LogStatus { DONE, PARTIALLY_DONE, NOT_DONE }

/**
 * De onde veio o registro. `WEB` e `ANDROID` existem na API (`HabitLogSource`);
 * `NOTIFICATION` é local e, na sincronização, deve ser enviado como `ANDROID`.
 */
enum class LogOrigin { NOTIFICATION, ANDROID, WEB }

/** Estado de um hábito ou de um dia, como a interface o mostra. */
enum class RecordState { DONE, PARTIAL, NOT_DONE, NONE }

/** Ícone/cor da categoria. A categoria em si é texto livre (como na API); só estas têm desenho próprio. */
enum class CategoryKind { READING, EXERCISE, STUDY, OTHER }

/**
 * Estado de sincronização. Sem conta, tudo fica em `LOCAL_ONLY`. Com conta: `PENDING` (a enviar), `SYNCED` e
 * `BLOCKED` (recusado pelo servidor, com pendência aberta; fica fora do envio até a pessoa agir).
 */
enum class SyncState { LOCAL_ONLY, PENDING, SYNCED, BLOCKED }
