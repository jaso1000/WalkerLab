package com.jaso1000.walkerlab.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jaso1000.walkerlab.R

/** The app's colours. */
object C {
    val brand = Color(0xFF5B8CFF)
    val background = Color(0xFF131419)
    val surface = Color(0xFF1D1F27)
    val surfaceAlt = Color(0xFF22242E)
    val border = Color(0x14FFFFFF)
    val text = Color(0xFFFFFFFF)
    val textSecondary = Color(0xFF9498A3)
    val textMuted = Color(0xFF6B6E79)
    val success = Color(0xFF34D399)
    val danger = Color(0xFFF0574F)
    val accent = Color(0xFFF5A623)
    val info = Color(0xFF8C7CF0)
    val green = Color(0xFF3FDA84)
    val sonarr = Color(0xFF3AB4EA)
    val infinidysk = Color(0xFF0194F7)
    val spin = Color(0xFFEC4899)
    val lidarr = Color(0xFF009252)
    val sabnzbd = Color(0xFFFDD835)
    val nzbget = Color(0xFFFF7043)
    val qbittorrent = Color(0xFF4A90E2)
    val transmission = Color(0xFF8D6E63)
    val overseerr = info
    val tautulli = Color(0xFFE5A00D)
    val portainer = Color(0xFF13C4CC)
    val lastfm = Color(0xFFD51007)
}

/** True on Android TV: D-pad focus, the side rail, the hero, bigger spacing. */
val LocalTv = staticCompositionLocalOf { false }

private val ionicons = FontFamily(Font(R.font.ionicons))

/** An Ionicons glyph (see Ion.kt), drawn at a fixed size whatever the text size setting. */
@Composable
fun Icon(glyph: String, size: Dp, tint: Color, modifier: Modifier = Modifier, label: String? = null) {
    val sp = with(LocalDensity.current) { size.toSp() }
    Text(
        glyph, color = tint, maxLines = 1, softWrap = false,
        style = TextStyle(fontFamily = ionicons, fontSize = sp, lineHeight = sp, platformStyle = PlatformTextStyle(includeFontPadding = false)),
        modifier = modifier.size(size).wrapContentSize(unbounded = true).clearAndSetSemantics { if (label != null) contentDescription = label },
    )
}

val SIDE_TV = 40.dp
val SIDE_PHONE = 16.dp
@Composable
fun side(): Dp = if (LocalTv.current) SIDE_TV else SIDE_PHONE
