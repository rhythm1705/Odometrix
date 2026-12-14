package app.odometrix.android.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed interface OdometrixKey : NavKey {
    @Serializable data object ServerSetup : OdometrixKey
    @Serializable data object Login : OdometrixKey
    @Serializable data class Activate(val token: String? = null) : OdometrixKey
    @Serializable data class Connect(val refreshVehicleId: String? = null) : OdometrixKey

    @Serializable data object Overview : OdometrixKey
    @Serializable data class VehicleSpatialStatus(val vehicleId: String) : OdometrixKey
    @Serializable data object Battery : OdometrixKey
    @Serializable data object PhantomDrain : OdometrixKey
    @Serializable data object Charging : OdometrixKey
    @Serializable data class ChargeSessionDetail(val sessionId: String) : OdometrixKey
    @Serializable data object Trips : OdometrixKey
    @Serializable data class TripDetail(val tripId: String) : OdometrixKey
    @Serializable data object Efficiency : OdometrixKey
    @Serializable data object VehicleHealth : OdometrixKey
    @Serializable data object Ownership : OdometrixKey
    @Serializable data class CustomDashboard(val slug: String) : OdometrixKey

    @Serializable data class Settings(val sectionId: String? = null) : OdometrixKey
    @Serializable data class ChartEditor(val chartId: String? = null) : OdometrixKey
    @Serializable data class ThemeStudio(val themeId: String) : OdometrixKey
    @Serializable data object Users : OdometrixKey
}

/** Maps a top-level navigation hub key to its dashboard scroll-state slug. */
fun OdometrixKey.dashboardScrollSlug(): String? = when (this) {
    OdometrixKey.Overview -> "dashboard"
    OdometrixKey.Battery -> "battery"
    OdometrixKey.Charging -> "charging"
    OdometrixKey.Trips -> "trips"
    else -> null
}
