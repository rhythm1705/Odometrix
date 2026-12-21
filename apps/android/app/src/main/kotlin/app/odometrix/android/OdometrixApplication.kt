package app.odometrix.android

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.odometrix.android.widgets.WidgetSnapshotStore
import app.odometrix.android.wear.WearAuthSyncManager
import app.odometrix.android.widgets.WidgetSyncWorker
import app.odometrix.core.data.OdometrixSessionRepository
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
class OdometrixApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    @Inject
    lateinit var authenticatedOkHttpClient: OkHttpClient

    @Inject
    lateinit var sessionRepository: OdometrixSessionRepository

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var wearAuthSyncManager: WearAuthSyncManager

    private val appInitScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        sessionRepository.setOnSessionClearedHook {
            WidgetSnapshotStore.clear(this@OdometrixApplication)
        }
        // Defer periodic WorkManager scheduling off the main thread for instant cold start
        appInitScope.launch {
            runCatching { WidgetSyncWorker.schedulePeriodic(this@OdometrixApplication) }
            runCatching { wearAuthSyncManager.startObserving() }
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
