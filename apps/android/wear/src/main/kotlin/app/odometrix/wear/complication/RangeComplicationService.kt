package app.odometrix.wear.complication

import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import app.odometrix.wear.sync.WearSnapshotStore
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlin.math.roundToInt

@AndroidEntryPoint
class RangeComplicationService : SuspendingComplicationDataSourceService() {

    @Inject
    lateinit var snapshotStore: WearSnapshotStore

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        buildShortText(type, rangeText = "245 mi", label = "R2")

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val snapshot = snapshotStore.load() ?: return null
        val miles = snapshot.rangeMiles?.roundToInt() ?: return null
        return buildShortText(request.complicationType, rangeText = "$miles mi", label = snapshot.model ?: "EV")
    }

    private fun buildShortText(
        type: ComplicationType,
        rangeText: String,
        label: String,
    ): ComplicationData? = when (type) {
        ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
            text = PlainComplicationText.Builder(rangeText).build(),
            contentDescription = PlainComplicationText.Builder("$label range $rangeText").build(),
        )
            .setTitle(PlainComplicationText.Builder(label).build())
            .build()

        else -> null
    }
}
