package app.odometrix.android.wear

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class WearSyncListenerService : WearableListenerService() {

    @Inject
    lateinit var wearAuthSyncManager: WearAuthSyncManager

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path == WearAuthSyncManager.AUTH_REQUEST_PATH) {
            serviceScope.launch {
                wearAuthSyncManager.pushCurrentSession()
            }
        }
    }
}
