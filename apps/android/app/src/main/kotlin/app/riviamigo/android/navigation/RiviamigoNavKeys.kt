package app.riviamigo.android.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed interface RiviamigoKey : NavKey {
    @Serializable data object ServerSetup : RiviamigoKey
    @Serializable data object Login : RiviamigoKey
    @Serializable data class Activate(val token: String? = null) : RiviamigoKey
    @Serializable data class Connect(val refreshVehicleId: String? = null) : RiviamigoKey

    @Serializable data object Overview : RiviamigoKey
    @Serializable data object Battery : RiviamigoKey
    @Serializable data object PhantomDrain : RiviamigoKey
    @Serializable data object Charging : RiviamigoKey
    @Serializable data class ChargeSessionDetail(val sessionId: String) : RiviamigoKey
    @Serializable data object Trips : RiviamigoKey
    @Serializable data class TripDetail(val tripId: String) : RiviamigoKey
    @Serializable data object Efficiency : RiviamigoKey
    @Serializable data object VehicleHealth : RiviamigoKey
    @Serializable data object Ownership : RiviamigoKey
    @Serializable data class CustomDashboard(val slug: String) : RiviamigoKey

    @Serializable data class Settings(val sectionId: String? = null) : RiviamigoKey
    @Serializable data class ChartEditor(val chartId: String? = null) : RiviamigoKey
    @Serializable data class ThemeStudio(val themeId: String) : RiviamigoKey
    @Serializable data object Users : RiviamigoKey
}
