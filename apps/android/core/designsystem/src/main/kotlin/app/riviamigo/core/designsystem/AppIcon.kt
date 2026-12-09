package app.riviamigo.core.designsystem

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Shared icon resolver mapping Riviamigo's Lucide / dashboard icon identifiers onto
 * consistent Material Rounded vector glyphs.
 */
object RiviamigoIcons {
    fun resolve(name: String?): ImageVector = when (name?.lowercase()?.removePrefix("lucide:")) {
        "battery", "battery-full" -> Icons.Rounded.BatteryFull
        "battery-charging" -> Icons.Rounded.BatteryChargingFull
        "zap", "bolt", "lightning" -> Icons.Rounded.Bolt
        "plug" -> Icons.Rounded.Power
        "route", "map-pin" -> Icons.Rounded.Route
        "navigation", "compass" -> Icons.Rounded.Explore
        "map" -> Icons.Rounded.Map
        "gauge", "speed" -> Icons.Rounded.Speed
        "activity", "heart-pulse", "health" -> Icons.Rounded.MonitorHeart
        "thermometer" -> Icons.Rounded.Thermostat
        "clock", "timer" -> Icons.Rounded.Schedule
        "dollar-sign", "cost", "wallet" -> Icons.Rounded.Payments
        "home" -> Icons.Rounded.Home
        "settings", "sliders" -> Icons.Rounded.Settings
        "trending-down" -> Icons.Rounded.TrendingDown
        "trending-up" -> Icons.Rounded.TrendingUp
        "refresh-cw" -> Icons.Rounded.Refresh
        "percent" -> Icons.Rounded.Percent
        "bar-chart", "chart" -> Icons.Rounded.BarChart
        "lock" -> Icons.Rounded.Lock
        "unlock" -> Icons.Rounded.LockOpen
        "truck", "pickup", "r1t" -> Icons.Rounded.LocalShipping
        "car", "suv", "r1s", "r2" -> Icons.Rounded.DirectionsCar
        "users", "people" -> Icons.Rounded.Group
        "wifi" -> Icons.Rounded.Wifi
        "shield", "security" -> Icons.Rounded.Shield
        "tag", "tags" -> Icons.Rounded.Label
        "sun" -> Icons.Rounded.LightMode
        "moon" -> Icons.Rounded.DarkMode
        "palette", "theme" -> Icons.Rounded.Palette
        "database", "backup" -> Icons.Rounded.Backup
        "key" -> Icons.Rounded.Key
        "globe", "external" -> Icons.Rounded.Public
        "terminal", "raw", "code" -> Icons.Rounded.DataObject
        "wrench", "service", "jobs" -> Icons.Rounded.Build
        "warning", "alert" -> Icons.Rounded.Warning
        "info" -> Icons.Rounded.Info
        "edit", "pencil" -> Icons.Rounded.Edit
        "trash", "delete" -> Icons.Rounded.Delete
        "save" -> Icons.Rounded.Save
        "download" -> Icons.Rounded.Download
        "upload" -> Icons.Rounded.Upload
        "share" -> Icons.Rounded.Share
        "plus", "add" -> Icons.Rounded.Add
        "check" -> Icons.Rounded.Check
        "close", "x" -> Icons.Rounded.Close
        "radio-tower" -> Icons.Rounded.Sensors
        "pause", "circle-pause" -> Icons.Rounded.PauseCircle
        "star" -> Icons.Rounded.Star
        "fullscreen", "expand" -> Icons.Rounded.OpenInFull
        "collapse" -> Icons.Rounded.CloseFullscreen
        else -> Icons.Rounded.ElectricCar
    }
}

@Composable
fun AppIcon(
    name: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    Icon(
        imageVector = RiviamigoIcons.resolve(name),
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint,
    )
}
