package app.odometrix.wear.tile

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material3.materialScope
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textButton
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import app.odometrix.wear.WearMainActivity
import app.odometrix.wear.sync.WearSnapshotStore
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.runBlocking
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.math.roundToInt

@AndroidEntryPoint
class OdometrixWearTileService : TileService() {

    @Inject
    lateinit var snapshotStore: WearSnapshotStore

    override fun onTileRequest(
        requestParams: RequestBuilders.TileRequest,
    ): ListenableFuture<TileBuilders.Tile> {
        val snapshot = runBlocking { snapshotStore.load() }
        val socText = snapshot?.batteryLevel?.roundToInt()?.let { "$it%" } ?: "--%"
        val rangeText = snapshot?.rangeMiles?.roundToInt()?.let { "$it mi" } ?: "-- mi"
        val statusText = when {
            snapshot?.chargerState?.contains("charg", ignoreCase = true) == true -> "Charging"
            snapshot?.powerState.equals("go", ignoreCase = true) -> "Driving"
            snapshot?.powerState.equals("sleep", ignoreCase = true) -> "Asleep"
            else -> "Ready"
        }
        val titleText = "${snapshot?.name ?: "Odometrix"} · $statusText"

        val openAppAction = ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(packageName)
                    .setClassName(WearMainActivity::class.java.name)
                    .build(),
            )
            .build()

        val clickable = ModifiersBuilders.Clickable.Builder()
            .setId("open_app")
            .setOnClick(openAppAction)
            .build()

        val layout = materialScope(
            context = this,
            deviceConfiguration = requestParams.deviceConfiguration,
        ) {
            primaryLayout(
                titleSlot = { text(titleText.layoutString) },
                mainSlot = { text("$socText · $rangeText".layoutString) },
                bottomSlot = {
                    textButton(
                        onClick = clickable,
                        labelContent = { text("Controls".layoutString) },
                    )
                },
            )
        }

        val tile = TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setFreshnessIntervalMillis(FRESHNESS_MS)
            .setTileTimeline(
                TimelineBuilders.Timeline.fromLayoutElement(layout),
            )
            .build()
        return immediateListenableFuture(tile)
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> =
        immediateListenableFuture(
            ResourceBuilders.Resources.Builder()
                .setVersion(RESOURCES_VERSION)
                .build(),
        )

    private fun <T> immediateListenableFuture(value: T): ListenableFuture<T> =
        object : ListenableFuture<T> {
            override fun addListener(listener: Runnable, executor: Executor) {
                executor.execute(listener)
            }
            override fun cancel(mayInterruptIfRunning: Boolean): Boolean = false
            override fun isCancelled(): Boolean = false
            override fun isDone(): Boolean = true
            override fun get(): T = value
            override fun get(timeout: Long, unit: TimeUnit): T = value
        }

    companion object {
        private const val RESOURCES_VERSION = "1"
        private const val FRESHNESS_MS = 15 * 60 * 1000L
    }
}
