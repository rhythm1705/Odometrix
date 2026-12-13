package app.riviamigo.core.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import app.riviamigo.core.model.ThemeDefinition
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

@Immutable
data class RiviamigoTokens(
    val isDark: Boolean,
    val isRad: Boolean,
    val bgPage: Color,
    val bgSurface: Color,
    val bgElevated: Color,
    val bgGlass: Color,
    val bgOverlay: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val textDisabled: Color,
    val textOnAccent: Color,
    val borderDefault: Color,
    val borderStrong: Color,
    val borderAccent: Color,
    val accent: Color,
    val accentHover: Color,
    val accentActive: Color,
    val accentMuted: Color,
    val statusPositive: Color,
    val statusWarning: Color,
    val statusDanger: Color,
    val statusInfo: Color,
    val chargingActive: Color,
    val chargingDone: Color,
    val chargingLimited: Color,
    val chargingAc: Color,
    val chargingDc: Color,
    val chargingDcfc: Color,
    val driveModeColors: Map<String, Color>,
    val chartGrid: Color,
    val chartSeries: List<Color>,
    val mapRoutes: List<Color>,
    val driveWaveLine: Color,
    val driveWaveCrest: Color,
) {
    fun seriesColor(slot: String): Color {
        val index = slot.removePrefix("series-").toIntOrNull()?.minus(1)
        if (index != null && index in chartSeries.indices) return chartSeries[index]
        return when (slot.lowercase()) {
            "accent", "amber" -> accent
            "success", "emerald" -> statusPositive
            "warning", "yellow" -> statusWarning
            "danger", "rose" -> statusDanger
            "info", "sky" -> statusInfo
            "muted" -> textSecondary
            else -> parseHexColorOrNull(slot) ?: chartSeries.first()
        }
    }

    fun statusToken(name: String): Color = when (name.lowercase()) {
        "positive", "success" -> statusPositive
        "warning" -> statusWarning
        "danger", "error" -> statusDanger
        "info" -> statusInfo
        "accent" -> accent
        else -> textSecondary
    }
}

fun parseHexColorOrNull(raw: String?): Color? {
    if (raw.isNullOrBlank()) return null
    val trimmed = raw.trim()
    if (trimmed.startsWith("#")) {
        val hex = trimmed.removePrefix("#")
        return runCatching {
            when (hex.length) {
                6 -> Color(0xFF000000L or hex.toLong(16))
                8 -> {
                    val rr = hex.substring(0, 2).toInt(16)
                    val gg = hex.substring(2, 4).toInt(16)
                    val bb = hex.substring(4, 6).toInt(16)
                    val aa = hex.substring(6, 8).toInt(16)
                    Color(rr, gg, bb, aa)
                }
                else -> null
            }
        }.getOrNull()
    }
    val rgbaMatch = Regex("""rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)(?:\s*,\s*([0-9.]+))?\s*\)""")
        .matchEntire(trimmed)
    if (rgbaMatch != null) {
        val r = rgbaMatch.groupValues[1].toInt().coerceIn(0, 255)
        val g = rgbaMatch.groupValues[2].toInt().coerceIn(0, 255)
        val b = rgbaMatch.groupValues[3].toInt().coerceIn(0, 255)
        val a = rgbaMatch.groupValues[4].toFloatOrNull()?.coerceIn(0f, 1f) ?: 1f
        return Color(r / 255f, g / 255f, b / 255f, a)
    }
    return null
}

object WcagContrast {
    fun relativeLuminance(color: Color): Double {
        fun channel(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }

    fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun passesAA(foreground: Color, background: Color): Boolean =
        contrastRatio(foreground, background) >= 4.5
}

object BuiltInTokens {
    val ClassicDark = RiviamigoTokens(
        isDark = true,
        isRad = false,
        bgPage = Color(0xFF0A0A0F),
        bgSurface = Color(0xFF12121A),
        bgElevated = Color(0xFF1A1A24),
        bgGlass = Color(0x991A1A24),
        bgOverlay = Color(0xB3000000),
        textPrimary = Color(0xFFFAFAFA),
        textSecondary = Color(0xFFA1A1A1),
        textTertiary = Color(0xFF71717A),
        textDisabled = Color(0xFF52525B),
        textOnAccent = Color(0xFF0A0A0F),
        borderDefault = Color(0x14FFFFFF),
        borderStrong = Color(0x26FFFFFF),
        borderAccent = Color(0x4DFD8304),
        accent = Color(0xFFFD8304),
        accentHover = Color(0xFFFDBA74),
        accentActive = Color(0xFFEA580C),
        accentMuted = Color(0x26FD8304),
        statusPositive = Color(0xFF10B981),
        statusWarning = Color(0xFFF59E0B),
        statusDanger = Color(0xFFF87171),
        statusInfo = Color(0xFF60A5FA),
        chargingActive = Color(0xFFFD8304),
        chargingDone = Color(0xFF10B981),
        chargingLimited = Color(0xFFF87171),
        chargingAc = Color(0xFF60A5FA),
        chargingDc = Color(0xFFA78BFA),
        chargingDcfc = Color(0xFFC084FC),
        driveModeColors = mapOf(
            "everyday" to Color(0xFF10B981),
            "conserve" to Color(0xFF60A5FA),
            "terrain" to Color(0xFF22D3EE),
            "sand" to Color(0xFFFBBF24),
            "rock" to Color(0xFFA78BFA),
            "rally" to Color(0xFFE879F9),
            "drift" to Color(0xFFFB7185),
            "towing" to Color(0xFFFB923C),
        ),
        chartGrid = Color(0x0FFFFFFF),
        chartSeries = listOf(
            Color(0xFFFD8304), Color(0xFFFACC15), Color(0xFF60A5FA), Color(0xFF10B981),
            Color(0xFFA78BFA), Color(0xFFF87171), Color(0xFF34D399), Color(0xFFFB923C),
            Color(0xFF818CF8), Color(0xFFFD8304), Color(0xFFFACC15), Color(0xFF60A5FA),
            Color(0xFF10B981), Color(0xFFA78BFA), Color(0xFFF87171), Color(0xFF34D399),
        ),
        mapRoutes = listOf(
            Color(0xFF60A5FA), Color(0xFF34D399), Color(0xFFA78BFA),
            Color(0xFFF472B6), Color(0xFFF59E0B), Color(0xFFF87171),
        ),
        driveWaveLine = Color(0xFF14A394),
        driveWaveCrest = Color(0xFFFDB515),
    )

    val ClassicLight = RiviamigoTokens(
        isDark = false,
        isRad = false,
        bgPage = Color(0xFFFAFAF7),
        bgSurface = Color(0xFFFFFFFF),
        bgElevated = Color(0xFFF4F4EE),
        bgGlass = Color(0xB3FFFFFF),
        bgOverlay = Color(0x66141418),
        textPrimary = Color(0xFF18181B),
        textSecondary = Color(0xFF52525B),
        textTertiary = Color(0xFF71717A),
        textDisabled = Color(0xFFA1A1A1),
        textOnAccent = Color(0xFFFAFAFA),
        borderDefault = Color(0x14141418),
        borderStrong = Color(0x2E141418),
        borderAccent = Color(0x59FD8304),
        accent = Color(0xFFFD8304),
        accentHover = Color(0xFFEA580C),
        accentActive = Color(0xFFC2410C),
        accentMuted = Color(0x1AFD8304),
        statusPositive = Color(0xFF059669),
        statusWarning = Color(0xFFD97706),
        statusDanger = Color(0xFFEF4444),
        statusInfo = Color(0xFF3B82F6),
        chargingActive = Color(0xFFFD8304),
        chargingDone = Color(0xFF059669),
        chargingLimited = Color(0xFFEF4444),
        chargingAc = Color(0xFF3B82F6),
        chargingDc = Color(0xFFA78BFA),
        chargingDcfc = Color(0xFFC084FC),
        driveModeColors = mapOf(
            "everyday" to Color(0xFF059669),
            "conserve" to Color(0xFF3B82F6),
            "terrain" to Color(0xFF22D3EE),
            "sand" to Color(0xFFFBBF24),
            "rock" to Color(0xFFA78BFA),
            "rally" to Color(0xFFE879F9),
            "drift" to Color(0xFFFB7185),
            "towing" to Color(0xFFFB923C),
        ),
        chartGrid = Color(0x14141418),
        chartSeries = listOf(
            Color(0xFFC96F08), Color(0xFFA16207), Color(0xFF2563EB), Color(0xFF047857),
            Color(0xFF7C3AED), Color(0xFFDC2626), Color(0xFF047857), Color(0xFFC2410C),
            Color(0xFF4F46E5), Color(0xFFC96F08), Color(0xFFA16207), Color(0xFF2563EB),
            Color(0xFF047857), Color(0xFF7C3AED), Color(0xFFDC2626), Color(0xFF047857),
        ),
        mapRoutes = listOf(
            Color(0xFF38BDF8), Color(0xFF34D399), Color(0xFFA78BFA),
            Color(0xFFF472B6), Color(0xFFF59E0B), Color(0xFFF87171),
        ),
        driveWaveLine = Color(0xFF0E8C80),
        driveWaveCrest = Color(0xFFE9A300),
    )

    val RadDark = RiviamigoTokens(
        isDark = true,
        isRad = true,
        bgPage = Color(0xFF082529),
        bgSurface = Color(0xFF10363B),
        bgElevated = Color(0xFF18464B),
        bgGlass = Color(0xAD18464B),
        bgOverlay = Color(0xBD070D10),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFFC4E3DF),
        textTertiary = Color(0xFF9CBDB9),
        textDisabled = Color(0xFF658B88),
        textOnAccent = Color(0xFF082529),
        borderDefault = Color(0x1AD6EFE6),
        borderStrong = Color(0x30D6EFE6),
        borderAccent = Color(0x5CFFB000),
        accent = Color(0xFFFFB000),
        accentHover = Color(0xFFFFD34E),
        accentActive = Color(0xFFF59A00),
        accentMuted = Color(0x2BFFB000),
        statusPositive = Color(0xFF38E8A5),
        statusWarning = Color(0xFFFFC43D),
        statusDanger = Color(0xFFFF7054),
        statusInfo = Color(0xFF36CEFF),
        chargingActive = Color(0xFFFFB000),
        chargingDone = Color(0xFF38E8A5),
        chargingLimited = Color(0xFFFF7054),
        chargingAc = Color(0xFF36CEFF),
        chargingDc = Color(0xFFB59AFF),
        chargingDcfc = Color(0xFFF077DA),
        driveModeColors = mapOf(
            "everyday" to Color(0xFF38E8A5),
            "conserve" to Color(0xFF36CEFF),
            "terrain" to Color(0xFF2AE0CB),
            "sand" to Color(0xFFFFD34E),
            "rock" to Color(0xFFB59AFF),
            "rally" to Color(0xFFF077DA),
            "drift" to Color(0xFFFF7054),
            "towing" to Color(0xFFFF9850),
        ),
        chartGrid = Color(0x17D6EFE6),
        chartSeries = listOf(
            Color(0xFFFFB000), Color(0xFFFF7054), Color(0xFF2AE0CB), Color(0xFF36CEFF),
            Color(0xFFB59AFF), Color(0xFFFF9850), Color(0xFF38E8A5), Color(0xFFFF93A7),
            Color(0xFF839FFF), Color(0xFFF4F36B), Color(0xFF7AE0FF), Color(0xFFFFAFC7),
            Color(0xFF8AE36C), Color(0xFFDAA1FF), Color(0xFFFFD34E), Color(0xFFA6C7C2),
        ),
        mapRoutes = listOf(
            Color(0xFFFF7054), Color(0xFF36CEFF), Color(0xFFFFD34E),
            Color(0xFFB59AFF), Color(0xFF38E8A5), Color(0xFFF077DA),
        ),
        driveWaveLine = Color(0xFF2AE0CB),
        driveWaveCrest = Color(0xFFFFB000),
    )

    val RadLight = RiviamigoTokens(
        isDark = false,
        isRad = true,
        bgPage = Color(0xFFFCFCFA),
        bgSurface = Color(0xFFFFFFFF),
        bgElevated = Color(0xFFF8FAF9),
        bgGlass = Color(0xE0FFFFFF),
        bgOverlay = Color(0x6B123B43),
        textPrimary = Color(0xFF123B43),
        textSecondary = Color(0xFF355F60),
        textTertiary = Color(0xFF527278),
        textDisabled = Color(0xFFA0AEAE),
        textOnAccent = Color(0xFFFFFFFF),
        borderDefault = Color(0x1A123B43),
        borderStrong = Color(0x2E123B43),
        borderAccent = Color(0x57C2410C),
        accent = Color(0xFFC2410C),
        accentHover = Color(0xFFA83B0F),
        accentActive = Color(0xFF8E2E0A),
        accentMuted = Color(0x24C2410C),
        statusPositive = Color(0xFF007A4B),
        statusWarning = Color(0xFF9C5D00),
        statusDanger = Color(0xFFD02D30),
        statusInfo = Color(0xFF007DA3),
        chargingActive = Color(0xFFC2410C),
        chargingDone = Color(0xFF007A4B),
        chargingLimited = Color(0xFFD02D30),
        chargingAc = Color(0xFF007DA3),
        chargingDc = Color(0xFF7945D8),
        chargingDcfc = Color(0xFFB02A91),
        driveModeColors = mapOf(
            "everyday" to Color(0xFF007A4B),
            "conserve" to Color(0xFF007DA3),
            "terrain" to Color(0xFF007C73),
            "sand" to Color(0xFF8D6A00),
            "rock" to Color(0xFF7945D8),
            "rally" to Color(0xFFB02A91),
            "drift" to Color(0xFFD02D30),
            "towing" to Color(0xFFB84D00),
        ),
        chartGrid = Color(0x1A123B43),
        chartSeries = listOf(
            Color(0xFFFFB000), Color(0xFFF26A2E), Color(0xFF008F8C), Color(0xFF435BD0),
            Color(0xFF7945D8), Color(0xFFB84D00), Color(0xFF00A86B), Color(0xFFB83461),
            Color(0xFF007C73), Color(0xFF697900), Color(0xFF16769B), Color(0xFFA74773),
            Color(0xFF478100), Color(0xFF9744B8), Color(0xFF8D6A00), Color(0xFF486A64),
        ),
        mapRoutes = listOf(
            Color(0xFFDE571E), Color(0xFF007DA3), Color(0xFFB87900),
            Color(0xFF7945D8), Color(0xFF007A4B), Color(0xFFB02A91),
        ),
        driveWaveLine = Color(0xFF008F8C),
        driveWaveCrest = Color(0xFFFFB000),
    )

    fun resolve(theme: ThemeDefinition?, isDark: Boolean): RiviamigoTokens {
        val isRad = theme?.legacyPalette == "rad" || theme?.id == "rad"
        val base = when {
            isRad && isDark -> RadDark
            isRad && !isDark -> RadLight
            isDark -> ClassicDark
            else -> ClassicLight
        }
        if (theme == null) return base
        val modeMap = if (isDark) theme.tokens.dark else theme.tokens.light
        fun tok(key: String, fallback: Color): Color = parseHexColorOrNull(modeMap[key]) ?: fallback
        val customSeries = (1..16).map { i ->
            val slot = "series-${i.toString().padStart(2, '0')}"
            val pair = theme.series[slot]
            val raw = if (isDark) pair?.dark else pair?.light
            parseHexColorOrNull(raw) ?: base.chartSeries[i - 1]
        }
        return base.copy(
            bgPage = tok("bg-page", base.bgPage),
            bgSurface = tok("bg-surface", base.bgSurface),
            bgElevated = tok("bg-elevated", base.bgElevated),
            textPrimary = tok("text-primary", base.textPrimary),
            textSecondary = tok("text-secondary", base.textSecondary),
            textTertiary = tok("text-tertiary", base.textTertiary),
            textOnAccent = tok("text-on-accent", base.textOnAccent),
            borderDefault = tok("border-default", base.borderDefault),
            borderStrong = tok("border-strong", base.borderStrong),
            borderAccent = tok("border-accent", base.borderAccent),
            accent = tok("accent", base.accent),
            accentHover = tok("accent-hover", base.accentHover),
            accentActive = tok("accent-active", base.accentActive),
            accentMuted = tok("accent-muted", base.accentMuted),
            statusPositive = tok("status-positive", base.statusPositive),
            statusWarning = tok("status-warning", base.statusWarning),
            statusDanger = tok("status-danger", base.statusDanger),
            statusInfo = tok("status-info", base.statusInfo),
            chartSeries = customSeries,
        )
    }
}
