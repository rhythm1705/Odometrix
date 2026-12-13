package app.riviamigo.core.data

import app.riviamigo.core.model.CanonicalTelemetryFrame
import app.riviamigo.core.model.TelemetryBatchResponse
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ClientPushFlushResult(
    val uploadedFrames: Int,
    val persistedFrames: Int,
    val remainingFrames: Int,
    val latestRecordedAt: String?,
)

/**
 * Bounded coroutine-safe FIFO ring buffer for `client_push` vehicles (BLE OBD-II dongles,
 * Euro-5 motorcycle adapters, BLE e-bikes). Retains unsent frames when offline or on transient
 * upload errors.
 */
class ClientPushSyncEngine(
    private val maxBufferedFrames: Int = 2_000,
    private val uploader: suspend (vehicleId: String, frames: List<CanonicalTelemetryFrame>) -> TelemetryBatchResponse,
) {
    private val mutex = Mutex()
    private val buffer = ArrayDeque<CanonicalTelemetryFrame>()

    suspend fun enqueue(frame: CanonicalTelemetryFrame) {
        mutex.withLock {
            while (buffer.size >= maxBufferedFrames) {
                buffer.removeFirst()
            }
            buffer.addLast(frame)
        }
    }

    suspend fun pendingCount(): Int = mutex.withLock { buffer.size }

    suspend fun flush(
        vehicleId: String,
        batchSize: Int = 100,
    ): ClientPushFlushResult {
        val safeBatchSize = batchSize.coerceIn(1, 2_000)
        var totalUploaded = 0
        var totalPersisted = 0
        var latestRecordedAt: String? = null

        while (true) {
            val batch = mutex.withLock {
                if (buffer.isEmpty()) {
                    emptyList()
                } else {
                    val count = minOf(safeBatchSize, buffer.size)
                    List(count) { index -> buffer[index] }
                }
            }
            if (batch.isEmpty()) break

            val response = uploader(vehicleId, batch)
            totalUploaded += response.acceptedFrames
            totalPersisted += response.persistedFrames
            if (response.latestRecordedAt != null) {
                latestRecordedAt = response.latestRecordedAt
            }

            mutex.withLock {
                repeat(minOf(batch.size, buffer.size)) {
                    buffer.removeFirst()
                }
            }
        }

        val remaining = pendingCount()
        return ClientPushFlushResult(
            uploadedFrames = totalUploaded,
            persistedFrames = totalPersisted,
            remainingFrames = remaining,
            latestRecordedAt = latestRecordedAt,
        )
    }
}
