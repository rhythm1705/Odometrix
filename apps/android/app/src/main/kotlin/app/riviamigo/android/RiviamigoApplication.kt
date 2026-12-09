package app.riviamigo.android

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.riviamigo.android.widgets.WidgetSyncWorker
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.svg.SvgDecoder
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltAndroidApp
class RiviamigoApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    @Inject
    lateinit var authenticatedOkHttpClient: OkHttpClient

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    private val appInitScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Defer periodic WorkManager scheduling off the main thread for instant cold start
        appInitScope.launch {
            runCatching { WidgetSyncWorker.schedulePeriodic(this@RiviamigoApplication) }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { authenticatedOkHttpClient }))
                add(SvgDecoder.Factory())
            }
            .build()
}
