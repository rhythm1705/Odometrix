package app.odometrix.wear.complication

import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import app.odometrix.wear.sync.WearSnapshotStore
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlin.math.roundToInt

@AndroidEntryPoint
class BatteryComplicationService : SuspendingComplicationDataSourceService() {

    @Inject
    lateinit var snapshotStore: WearSnapshotStore

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        buildComplicationData(type, soc = 78f, label = "R2")

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val snapshot = snapshotStore.load()
        val soc = snapshot?.batteryLevel?.toFloat()?.coerceIn(0f, 100f) ?: return null
        val label = snapshot.model ?: "EV"
        return buildComplicationData(request.complicationType, soc = soc, label = label)
    }

    private fun buildComplicationData(
        type: ComplicationType,
        soc: Float,
        label: String,
    ): ComplicationData? {
        val valueText = "${soc.roundToInt()}%"
        return when (type) {
            ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(
                value = soc,
                min = 0f,
                max = 100f,
                contentDescription = PlainComplicationText.Builder("$label battery $valueText").build(),
            )
                .setText(PlainComplicationText.Builder(valueText).build())
                .setTitle(PlainComplicationText.Builder(label).build())
                .build()

            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = PlainComplicationText.Builder(valueText).build(),
                contentDescription = PlainComplicationText.Builder("$label battery $valueText").build(),
            )
                .setTitle(PlainComplicationText.Builder(label).build())
                .build()

            else -> null
        }
    }
}
