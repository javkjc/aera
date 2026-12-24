package com.zeren.aera.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * DSH Web semantic tokens, extracted from the installed
 * @deepseek-ai/dsh-client-ui-theme design-platform.css (dark + light).
 * Field names are retained for the mobile component surface; values are DSH Web's.
 */
/** Runtime-switchable Aera palette; all colors read these Compose states. */
object DshAppearance {
    private val modeState = mutableStateOf("system")
    private val systemDarkState = mutableStateOf(true)
    val mode: String get() = modeState.value
    val useDark: Boolean get() = when (modeState.value) {
        "dark" -> true
        "light" -> false
        else -> systemDarkState.value
    }
    fun setMode(mode: String) { modeState.value = mode }
    fun setSystemDark(dark: Boolean) { systemDarkState.value = dark }
}

object DshPalette {
    // dark: deep slate-ink surfaces, cobalt blue primary accent, glacial cyan tertiary
    val Ink: Color get() = if (DshAppearance.useDark) Color(0xFF0D1117) else DshLightPalette.Ink
    val Surface: Color get() = if (DshAppearance.useDark) Color(0xFF111620) else DshLightPalette.Surface
    val SurfaceRaised: Color get() = if (DshAppearance.useDark) Color(0xFF171E2B) else DshLightPalette.SurfaceRaised
    val SurfaceHigh: Color get() = if (DshAppearance.useDark) Color(0xFF1E2738) else DshLightPalette.SurfaceHigh
    val SurfaceVariant: Color get() = if (DshAppearance.useDark) Color(0xFF232D40) else DshLightPalette.SurfaceVariant
    val SurfaceSunken: Color get() = if (DshAppearance.useDark) Color(0xFF0B0F15) else DshLightPalette.SurfaceSunken
    val Divider: Color get() = if (DshAppearance.useDark) Color(0x1FFFFFFF) else DshLightPalette.Divider
    val Outline: Color get() = if (DshAppearance.useDark) Color(0x33FFFFFF) else DshLightPalette.Outline
    val Text: Color get() = if (DshAppearance.useDark) Color(0xFFF3F6FA) else DshLightPalette.Text
    val TextSecondary: Color get() = if (DshAppearance.useDark) Color(0xFFB8C4D6) else DshLightPalette.TextSecondary
    val TextMuted: Color get() = if (DshAppearance.useDark) Color(0xFF8393AA) else DshLightPalette.TextMuted

    val Amber: Color get() = if (DshAppearance.useDark) Color(0xFF4D8DFF) else DshLightPalette.Amber
    val OnAmber: Color get() = if (DshAppearance.useDark) Color(0xFFFFFFFF) else DshLightPalette.OnAmber
    val AmberContainer: Color get() = if (DshAppearance.useDark) Color(0xFF1E3359) else DshLightPalette.AmberContainer
    val SecondaryContainer: Color get() = if (DshAppearance.useDark) Color(0xFF222E44) else DshLightPalette.SecondaryContainer

    val UserBubble: Color get() = if (DshAppearance.useDark) Color(0xFF172235) else DshLightPalette.UserBubble
    val UserBubbleBorder: Color get() = if (DshAppearance.useDark) Color(0x2E4D8DFF) else DshLightPalette.UserBubbleBorder
    val CodeBackground: Color get() = if (DshAppearance.useDark) Color(0xFF0B0F15) else DshLightPalette.CodeBackground
    val InlineCodeBackground: Color get() = if (DshAppearance.useDark) Color(0xFF1A2333) else DshLightPalette.InlineCodeBackground
    val CodeText: Color get() = if (DshAppearance.useDark) Color(0xFFD5DFEC) else DshLightPalette.CodeText
    val FileCard: Color get() = if (DshAppearance.useDark) Color(0xFF1A2333) else DshLightPalette.FileCard
    val ToolBackground: Color get() = if (DshAppearance.useDark) Color(0xFF0E141E) else DshLightPalette.ToolBackground

    val Danger: Color get() = if (DshAppearance.useDark) Color(0xFFF25A5A) else DshLightPalette.Danger
    val AuthDanger: Color get() = if (DshAppearance.useDark) Color(0xFFF25A5A) else DshLightPalette.AuthDanger
    val Warning: Color get() = if (DshAppearance.useDark) Color(0xFFF59E0B) else DshLightPalette.Warning
    val Success: Color get() = if (DshAppearance.useDark) Color(0xFF22C55E) else DshLightPalette.Success
    val SuccessContainer: Color get() = if (DshAppearance.useDark) Color(0xFF163326) else DshLightPalette.SuccessContainer
    val SuccessText: Color get() = if (DshAppearance.useDark) Color(0xFF4ED17E) else DshLightPalette.SuccessText
    val Tertiary: Color get() = if (DshAppearance.useDark) Color(0xFF38BDF8) else DshLightPalette.Tertiary
    val OnTertiary: Color get() = if (DshAppearance.useDark) Color(0xFF081421) else DshLightPalette.OnTertiary
}

/** Light twin of the same semantic token names for the system/light theme. */
internal object DshLightPalette {
    val Ink = Color(0xFFF8FAFC)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceRaised = Color(0xFFFFFFFF)
    val SurfaceHigh = Color(0xFFF1F5F9)
    val SurfaceVariant = Color(0xFFEFF3F8)
    val SurfaceSunken = Color(0xFFF1F5F9)
    val Divider = Color(0x140F172A)
    val Outline = Color(0x260F172A)
    val Text = Color(0xFF0F172A)
    val TextSecondary = Color(0xFF475569)
    val TextMuted = Color(0xFF64748B)

    val Amber = Color(0xFF2563EB)
    val OnAmber = Color(0xFFFFFFFF)
    val AmberContainer = Color(0xFFDBEAFE)
    val SecondaryContainer = Color(0xFFE8EEF8)

    val UserBubble = Color(0xFFEFF6FF)
    val UserBubbleBorder = Color(0x292563EB)
    val CodeBackground = Color(0xFFF1F5F9)
    val InlineCodeBackground = Color(0xFFEFF3F8)
    val CodeText = Color(0xFF0F172A)
    val FileCard = Color(0xFFF1F5F9)
    val ToolBackground = Color(0xFFF8FAFC)

    val Danger = Color(0xFFDC2626)
    val AuthDanger = Color(0xFFEF4444)
    val Warning = Color(0xFFF59E0B)
    val Success = Color(0xFF22C55E)
    val SuccessContainer = Color(0xFFDCFCE7)
    val SuccessText = Color(0xFF15803D)
    val Tertiary = Color(0xFF0284C7)
    val OnTertiary = Color(0xFFFFFFFF)
}

/** The compact type scale shared by the five primary screens. */
object DshType {
    val ScreenTitle = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold)
    val SectionTitle = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
    val Title = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
    val TitleSmall = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
    val Body = TextStyle(fontSize = 15.sp, lineHeight = 23.sp)
    val BodySmall = TextStyle(fontSize = 13.sp, lineHeight = 19.sp)
    val Meta = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
    val Caption = TextStyle(fontSize = 11.sp, lineHeight = 14.sp)
    val Mono = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, fontFamily = FontFamily.Monospace)
    val MonoSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontFamily = FontFamily.Monospace)
}
