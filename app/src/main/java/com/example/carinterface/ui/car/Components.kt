package com.example.carinterface.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Texto com a cor do painel por padrão. */
@Composable
fun T(
    text: String,
    size: TextUnit = 14.sp,
    color: Color = LocalPalette.current.text,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = size,
        fontWeight = weight,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        lineHeight = size * 1.25f,
    )
}

/** Botão redondo só com ícone. */
@Composable
fun RoundIcon(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    size: Dp = 38.dp,
    iconSize: Dp = 19.dp,
    bg: Color = LocalPalette.current.surface,
    fg: Color = LocalPalette.current.text,
    border: Color? = LocalPalette.current.line,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .then(if (border != null) Modifier.border(1.dp, border, CircleShape) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(iconSize))
    }
}

/** Botão em forma de pílula, usado para destinos e sugestões. */
@Composable
fun Chip(text: String, onClick: () -> Unit, hint: String? = null) {
    val p = LocalPalette.current
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(p.surface2)
            .border(1.dp, p.line, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        T(text, 16.sp, weight = FontWeight.Medium, maxLines = 1)
        if (hint != null) T(hint, 13.sp, p.muted, maxLines = 1)
    }
}

/** Barra fina de progresso. */
@Composable
fun ProgressLine(fraction: Float, track: Color, fill: Color, modifier: Modifier = Modifier) {
    Box(modifier.height(4.dp).clip(RoundedCornerShape(4.dp)).background(track)) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .clip(RoundedCornerShape(4.dp))
                .background(fill)
        )
    }
}

/**
 * Barra da música que dá para arrastar: encosta o dedo e leva para frente ou para trás.
 * Enquanto arrasta mostra o tempo escolhido; ao soltar, manda o player pular para lá.
 */
@Composable
fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    track: Color,
    fill: Color,
    modifier: Modifier = Modifier,
    showTimes: Boolean = false,
    timeColor: Color = fill,
) {
    val actions = LocalActions.current
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    var widthPx by remember { mutableIntStateOf(1) }
    val enabled = durationMs > 0
    val frac = dragFrac ?: if (enabled) positionMs / durationMs.toFloat() else 0f
    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
                .pointerInput(enabled, durationMs) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { o -> actions.seekTo(((o.x / widthPx).coerceIn(0f, 1f) * durationMs).toLong()) }
                }
                .pointerInput(enabled, durationMs) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragFrac = (o.x / widthPx).coerceIn(0f, 1f) },
                        onHorizontalDrag = { ch, dx -> ch.consume(); dragFrac = ((dragFrac ?: 0f) + dx / widthPx).coerceIn(0f, 1f) },
                        onDragEnd = { dragFrac?.let { actions.seekTo((it * durationMs).toLong()) }; dragFrac = null },
                        onDragCancel = { dragFrac = null },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val thick = if (dragFrac != null) 8.dp else 5.dp
            Box(Modifier.fillMaxWidth().height(thick).clip(RoundedCornerShape(4.dp)).background(track)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(frac.coerceIn(0f, 1f)).clip(RoundedCornerShape(4.dp)).background(fill))
            }
            if (enabled) {
                Row(Modifier.fillMaxWidth()) {
                    if (frac > 0.001f) Spacer(Modifier.weight(frac.coerceIn(0.001f, 1f)))
                    Box(Modifier.offset(x = (-7).dp).size(if (dragFrac != null) 18.dp else 14.dp).clip(CircleShape).background(fill))
                    if (frac < 0.999f) Spacer(Modifier.weight((1f - frac).coerceIn(0.001f, 1f)))
                }
            }
        }
        if (showTimes) {
            Row(Modifier.fillMaxWidth()) {
                T(formatMs(if (enabled) (frac * durationMs).toLong() else positionMs), 12.sp, timeColor.copy(alpha = .75f))
                Spacer(Modifier.weight(1f))
                T(if (enabled) formatMs(durationMs) else "--:--", 12.sp, timeColor.copy(alpha = .75f))
            }
        }
    }
}

/** Controles de música: anterior, tocar/pausar, próxima. */
@Composable
fun Transport(state: CarState, fg: Color, mainBg: Color, mainFg: Color, small: Boolean = false) {
    val actions = LocalActions.current
    val side = if (small) 34.dp else 50.dp
    val main = if (small) 40.dp else 58.dp
    val icon = if (small) 18.dp else 24.dp
    Row(horizontalArrangement = Arrangement.spacedBy(if (small) 2.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(CarIcons.Prev, "Faixa anterior", { actions.previous() }, side, icon, Color.Transparent, fg, null)
        RoundIcon(
            if (state.playing) CarIcons.Pause else CarIcons.Play,
            "Pausar ou tocar",
            { actions.playPause() },
            main, icon, mainBg, mainFg, null,
        )
        RoundIcon(CarIcons.Next, "Próxima faixa", { actions.next() }, side, icon, Color.Transparent, fg, null)
    }
}

/** Botões das telas. Em linha no velocímetro; em coluna na lateral do mapa. */
@Composable
fun NavButtons(state: CarState, vertical: Boolean, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val items = listOf(
        Triple(Screen.Home, CarIcons.Home, "Início"),
        Triple(Screen.Map, CarIcons.Nav, "Mapa"),
        Triple(Screen.Music, CarIcons.Music, "Músicas"),
        Triple(Screen.Media, CarIcons.PlayBox, "Vídeo"),
        Triple(Screen.Settings, CarIcons.Tune, "Ajustes"),
    )
    @Composable
    fun Item(screen: Screen, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, m: Modifier) {
        val active = state.screen == screen || (screen == Screen.Home && state.screen == Screen.Weather)
        Box(
            m.clip(RoundedCornerShape(15.dp))
                .background(if (active) p.surface2 else Color.Transparent)
                .clickable { state.videoFullscreen = false; state.screen = screen },
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = if (active) p.text else p.muted, modifier = Modifier.size(21.dp)) }
    }
    if (vertical) {
        Column(
            modifier.clip(RoundedCornerShape(20.dp)).background(p.glass).border(1.dp, p.line, RoundedCornerShape(20.dp)).padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) { items.forEach { (s, i, l) -> Item(s, i, l, Modifier.size(42.dp)) } }
    } else {
        Row(
            modifier.clip(RoundedCornerShape(20.dp)).background(p.rail).padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) { items.forEach { (s, i, l) -> Item(s, i, l, Modifier.weight(1f).height(48.dp)) } }
    }
}
