package app.odometrix.wear.sync

import app.odometrix.core.model.WearLiveActivityPayload
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

@AndroidEntryPoint
class WearSessionListenerService : WearableListenerService() {

    @Inject
    lateinit var syncClient: WearSessionSyncClient

    @Inject
    lateinit var liveActivityNotifier: WearLiveActivityNotifier

    @Inject
    lateinit var json: Json

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        for (event in dataEvents) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            val path = event.dataItem.uri.path
            val payloadJson = DataMapItem.fromDataItem(event.dataItem)
                .dataMap
                .getString(WearSessionSyncClient.KEY_PAYLOAD_JSON)
                ?.takeIf { it.isNotBlank() }
                ?: continue

            when (path) {
                WearSessionSyncClient.AUTH_SESSION_PATH -> {
                    serviceScope.launch {
                        syncClient.applySyncPayloadJson(payloadJson)
                    }
                }

                LIVE_ACTIVITY_PATH -> {
                    runCatching {
                        json.decodeFromString<WearLiveActivityPayload>(payloadJson)
                    }.getOrNull()?.let { payload ->
                        liveActivityNotifier.update(payload)
                    }
                }
            }
        }
    }

    companion object {
        const val LIVE_ACTIVITY_PATH = "/odometrix/live_activity"
    }
}
