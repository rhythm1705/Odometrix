package app.odometrix.wear.sync

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class WearSessionListenerService : WearableListenerService() {

    @Inject
    lateinit var syncClient: WearSessionSyncClient

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED &&
                event.dataItem.uri.path == WearSessionSyncClient.AUTH_SESSION_PATH
            ) {
                val json = DataMapItem.fromDataItem(event.dataItem)
                    .dataMap
                    .getString(WearSessionSyncClient.KEY_PAYLOAD_JSON)
                if (!json.isNullOrBlank()) {
                    serviceScope.launch {
                        syncClient.applySyncPayloadJson(json)
                    }
                }
            }
        }
    }
}
