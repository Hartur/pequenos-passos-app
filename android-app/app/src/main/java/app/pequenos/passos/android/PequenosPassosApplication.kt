package app.pequenos.passos.android

import android.app.Application
import app.pequenos.passos.android.data.sync.SyncController
import app.pequenos.passos.android.data.sync.SyncControllerProvider

/** Aplicação do Pequenos Passos. Guarda o container de dependências manual. */
class PequenosPassosApplication : Application(), SyncControllerProvider {

    lateinit var container: AppContainer
        private set

    override val syncController: SyncController get() = container.syncController

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.reminderNotifier.ensureChannel()
        container.startModeTracking()
    }
}
