package com.example.carinterface.ui.car

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Ícones de traço, os mesmos da demo. Feitos à mão para não depender
 * da biblioteca de ícones do Material.
 */
private fun icon(name: String, vararg paths: String, filled: Boolean = false): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        paths.forEach { d ->
            addPath(
                pathData = addPathNodes(d),
                fill = if (filled) SolidColor(Color.Black) else null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = if (filled) 1.5f else 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

object CarIcons {
    val Mic by lazy { icon("mic", "M9 5a3 3 0 0 1 6 0v6a3 3 0 0 1 -6 0z", "M19 10v1a7 7 0 0 1 -14 0v-1", "M12 18v4") }
    val Home by lazy { icon("home", "M3 10.5L12 3l9 7.5V20a1 1 0 0 1 -1 1h-5v-6h-6v6H4a1 1 0 0 1 -1 -1z") }
    val Nav by lazy { icon("nav", "M3 11L22 2L13 21L11 13z") }
    val PlayBox by lazy { icon("playbox", "M6 4h12a4 4 0 0 1 4 4v8a4 4 0 0 1 -4 4H6a4 4 0 0 1 -4 -4V8a4 4 0 0 1 4 -4z", "M10 9l5.5 3L10 15z") }
    val Tune by lazy { icon("tune", "M4 7h3M11.5 7h8.5", "M4 17h8.5M17.5 17h2.5", "M11.5 7a2.5 2.5 0 1 1 -5 0a2.5 2.5 0 1 1 5 0z", "M17.5 17a2.5 2.5 0 1 1 -5 0a2.5 2.5 0 1 1 5 0z") }
    val Sun by lazy { icon("sun", "M16.5 12a4.5 4.5 0 1 1 -9 0a4.5 4.5 0 1 1 9 0z", "M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4 -1.4M17.7 6.3l1.4 -1.4") }
    val Moon by lazy { icon("moon", "M20.5 14.2A8.5 8.5 0 1 1 9.8 3.5a7 7 0 0 0 10.7 10.7z") }
    val Lock by lazy { icon("lock", "M6.5 11h11a2.5 2.5 0 0 1 2.5 2.5v5a2.5 2.5 0 0 1 -2.5 2.5h-11A2.5 2.5 0 0 1 4 18.5v-5A2.5 2.5 0 0 1 6.5 11z", "M8 11V8a4 4 0 0 1 8 0v3") }
    val Prev by lazy { icon("prev", "M18 19L9 12L18 5z", "M6 5v14", filled = true) }
    val Next by lazy { icon("next", "M6 5L15 12L6 19z", "M18 5v14", filled = true) }
    val Play by lazy { icon("play", "M7 4L20 12L7 20z", filled = true) }
    val Pause by lazy { icon("pause", "M6 4h4v16H6z", "M14 4h4v16h-4z", filled = true) }
    val Phone by lazy { icon("phone", "M22 16.9v3a2 2 0 0 1 -2.2 2a19.8 19.8 0 0 1 -8.6 -3.1a19.5 19.5 0 0 1 -6 -6A19.8 19.8 0 0 1 2.1 4.2A2 2 0 0 1 4.1 2h3a2 2 0 0 1 2 1.7c0.1 0.9 0.4 1.9 0.7 2.8a2 2 0 0 1 -0.5 2.1L8.1 9.9a16 16 0 0 0 6 6l1.3 -1.3a2 2 0 0 1 2.1 -0.4c0.9 0.3 1.9 0.6 2.8 0.7a2 2 0 0 1 1.7 2z") }
    val MicOff by lazy { icon("micoff", "M3 3l18 18", "M9 9v2a3 3 0 0 0 5.1 2.1", "M15 9.3V5a3 3 0 0 0 -5.9 -0.6", "M17 16.9A7 7 0 0 1 5 11v-1", "M19 10v1a7 7 0 0 1 -0.1 1.2", "M12 18v4") }
    val Speaker by lazy { icon("speaker", "M11 5L6 9H2v6h4l5 4z", "M15.5 8.5a5 5 0 0 1 0 7", "M19 5a10 10 0 0 1 0 14") }
    val Pin by lazy { icon("pin", "M12 21s-7 -6.2 -7 -11.5a7 7 0 0 1 14 0c0 5.3 -7 11.5 -7 11.5z", "M14.5 9.5a2.5 2.5 0 1 1 -5 0a2.5 2.5 0 1 1 5 0z") }
    val Close by lazy { icon("close", "M18 6L6 18", "M6 6l12 12") }
    val Turn by lazy { icon("turn", "M6 21v-8a4 4 0 0 1 4 -4h9", "M15 5l4 4l-4 4") }
    val Send by lazy { icon("send", "M4 12h14", "M12 6l6 6l-6 6") }
    val Calendar by lazy { icon("calendar", "M5 5h14a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V7a2 2 0 0 1 2 -2z", "M3 10h18", "M8 3v4M16 3v4") }
    val SpeakerOff by lazy { icon("speakeroff", "M11 5L6 9H2v6h4l5 4z", "M22 9l-6 6", "M16 9l6 6") }
    val Music by lazy { icon("music", "M9 18V5l12 -2v13", "M9 18a3 3 0 1 1 -6 0a3 3 0 1 1 6 0z", "M21 16a3 3 0 1 1 -6 0a3 3 0 1 1 6 0z") }
    val Search by lazy { icon("search", "M17 11a6 6 0 1 1 -12 0a6 6 0 1 1 12 0z", "M21 21l-5.6 -5.6") }
    val Back by lazy { icon("back", "M19 12H5", "M12 19l-7 -7l7 -7") }
    val News by lazy { icon("news", "M4 5h12a2 2 0 0 1 2 2v12H6a2 2 0 0 1 -2 -2z", "M18 9h2v8a2 2 0 0 1 -2 2", "M8 9h6M8 13h6") }
}
