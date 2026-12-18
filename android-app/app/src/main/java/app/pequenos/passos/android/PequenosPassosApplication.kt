package app.pequenos.passos.android

import android.app.Application

/** Aplicação do Pequenos Passos. Guarda o container de dependências manual. */
class PequenosPassosApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.reminderNotifier.ensureChannel()
        container.startModeTracking()
    }
}
