package app.unbuilt

import android.app.Application
import kotlinx.coroutines.launch

class UnbuiltApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.sync.start()
        container.scope.launch {
            val s = container.settings.current()
            if (!s.samplesSeeded) {
                container.projects.seedSamples()
                container.settings.update { it.copy(samplesSeeded = true) }
            }
        }
    }
}
