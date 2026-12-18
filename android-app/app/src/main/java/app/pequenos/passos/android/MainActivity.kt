package app.pequenos.passos.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import app.pequenos.passos.android.reminders.QuickAction
import app.pequenos.passos.android.reminders.ReminderIntents
import app.pequenos.passos.android.ui.PequenosPassosApp
import app.pequenos.passos.android.ui.theme.PequenosPassosTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** Rota pedida por uma notificação; a interface a consome (navega) e limpa. */
    private var launchRoute by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PequenosPassosApplication).container
        setContent {
            PequenosPassosTheme {
                PequenosPassosApp(container, launchRoute, onLaunchRouteHandled = { launchRoute = null })
            }
        }
        if (savedInstanceState == null) {
            handleIntent(intent)
            // Alarmes somem ao forçar a parada do app; ao abrir, garante que todos estejam agendados.
            lifecycleScope.launch { runCatching { container.reminderScheduler.refreshAll() } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /**
     * Ação de registro rápido que abre o aplicativo: salva primeiro (idempotente) e só então mostra a
     * complementação. Rota direta (aviso de limite) apenas navega.
     */
    private fun handleIntent(intent: Intent) {
        // Aberto pelos recentes, o Android reenvia o intent que criou a tarefa: repetir a ação recriaria um
        // registro que a pessoa já desmarcou depois.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.getStringExtra(ReminderIntents.EXTRA_ROUTE)?.let { launchRoute = it }
        val action = intent.getStringExtra(ReminderIntents.EXTRA_QUICK_ACTION)?.let { runCatching { QuickAction.valueOf(it) }.getOrNull() }
        val habitId = ReminderIntents.habitIdOf(intent)
        val date = ReminderIntents.dateOf(intent)
        if (action == null || habitId == null || date == null) return
        // O mesmo intent pode voltar (recriação da tela): a chave determinística do registro garante que nada se repete.
        intent.removeExtra(ReminderIntents.EXTRA_QUICK_ACTION)
        val container = (application as PequenosPassosApplication).container
        lifecycleScope.launch {
            launchRoute = container.quickActionHandler.record(action, habitId, date, interactive = true).route
        }
    }
}
