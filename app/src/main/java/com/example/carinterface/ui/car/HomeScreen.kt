package com.example.carinterface.ui.car

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

private val cardShape = RoundedCornerShape(26.dp)

@Composable
fun HomeScreen(state: CarState) {
    Column(Modifier.fillMaxSize()) {
        TopBar(state)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MapCard(state, Modifier.weight(1.15f).fillMaxHeight())
            Column(Modifier.weight(2f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MusicCard(state, Modifier.weight(1f).fillMaxWidth())
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WeatherCard(Modifier.weight(1f).fillMaxHeight())
                    MarketCard(state, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        NewsStrip(Modifier.fillMaxWidth().height(36.dp))
    }
}

@Composable
private fun TopBar(state: CarState) {
    val p = LocalPalette.current
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val part = when { hour < 12 -> "Bom dia"; hour < 18 -> "Boa tarde"; else -> "Boa noite" }
    val greeting = if (state.userName.isBlank()) part else "$part, ${state.userName}"
    Row(Modifier.fillMaxWidth().height(40.dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        T(greeting, 22.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1)
        Row(
            Modifier
                .height(38.dp)
                .clip(RoundedCornerShape(50))
                .background(p.surface)
                .border(1.dp, p.line, RoundedCornerShape(50))
                .clickable { state.screen = Screen.Media }
                .padding(start = 12.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                if (state.moving) CarIcons.Lock else CarIcons.PlayBox, null,
                tint = if (state.moving) p.muted else p.sky, modifier = Modifier.size(18.dp),
            )
            T(if (state.moving) "Vídeo bloqueado" else "Vídeo liberado", 14.sp, if (state.moving) p.muted else p.text, FontWeight.Medium)
        }
        Spacer(Modifier.width(8.dp))
        RoundIcon(if (state.night) CarIcons.Sun else CarIcons.Moon, "Alternar modo dia e noite", { state.night = !state.night })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapCard(state: CarState, modifier: Modifier) {
    val p = LocalPalette.current
    Box(modifier.clip(cardShape).background(p.surface).clickable { state.screen = Screen.Map }) {
        MapArt(Modifier.fillMaxSize(), showRoute = false, routeProgress = 0f, car = Offset(320f, 300f))
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to p.surface))
                .padding(start = 14.dp, end = 14.dp, top = 40.dp, bottom = 14.dp)
        ) {
            val r = state.route
            T(
                if (r == null) "Para onde vamos?" else "${r.dest}, ${r.minutes} min",
                19.sp, weight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(start = 2.dp),
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Casa", { state.startRoute("Casa") }, "12 min")
                Chip("Trabalho", { state.startRoute("Trabalho") }, "25 min")
            }
        }
    }
}

@Composable
private fun MusicCard(state: CarState, modifier: Modifier) {
    Box(
        modifier
            .clip(cardShape)
            .background(Color(0xFF1C1030))
            .drawBehind {
                drawRect(Brush.radialGradient(listOf(Color(0xCCFF7A45), Color.Transparent), Offset(size.width * .2f, size.height * .3f), size.width * .45f))
                drawRect(Brush.radialGradient(listOf(Color(0xCC6A3CFF), Color.Transparent), Offset(size.width * .7f, size.height * .65f), size.width * .5f))
                drawRect(Brush.radialGradient(listOf(Color(0x991FB6FF), Color.Transparent), Offset(size.width * .5f, size.height * 1.1f), size.width * .45f))
                drawRect(Brush.horizontalGradient(listOf(Color(0x8C0A0618), Color(0x260A0618))))
            }
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AlbumArt(Modifier.size(62.dp), 16)
                Column(Modifier.weight(1f)) {
                    T(state.track.title, 19.sp, Color.White, FontWeight.Medium, maxLines = 1)
                    T(state.track.artist, 14.sp, Color.White.copy(alpha = .75f), maxLines = 1)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ProgressLine(state.trackPos / state.track.length.toFloat(), Color.White.copy(alpha = .22f), Color.White, Modifier.weight(1f))
                Transport(state, Color.White, Color.White, Color(0xFF1C1030))
            }
        }
    }
}

@Composable
fun AlbumArt(modifier: Modifier, radius: Int) {
    Box(
        modifier
            .clip(RoundedCornerShape(radius.dp))
            .background(Color(0xFF241446))
            .drawBehind {
                drawRect(Brush.radialGradient(listOf(Color(0xFFFF9A5A), Color.Transparent), Offset(size.width * .3f, size.height * .3f), size.width * .6f))
                drawRect(Brush.radialGradient(listOf(Color(0xFF6A3CFF), Color.Transparent), Offset(size.width * .8f, size.height * .8f), size.width * .7f))
            }
    )
}

@Composable
private fun WeatherCard(modifier: Modifier) {
    val p = LocalPalette.current
    val spin = rememberInfiniteTransition(label = "sun")
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(40_000, easing = LinearEasing)), label = "rays")
    Box(modifier.clip(cardShape).background(p.surface)) {
        Canvas(Modifier.size(86.dp).align(Alignment.TopEnd).offset(x = 14.dp, y = (-14).dp)) {
            val c = center
            val u = size.minDimension / 100f
            drawCircle(p.sun, 20 * u, c)
            rotate(angle, c) {
                val rays = listOf(
                    Offset(50f, 12f) to Offset(50f, 22f), Offset(50f, 78f) to Offset(50f, 88f),
                    Offset(12f, 50f) to Offset(22f, 50f), Offset(78f, 50f) to Offset(88f, 50f),
                    Offset(23f, 23f) to Offset(30f, 30f), Offset(70f, 70f) to Offset(77f, 77f),
                    Offset(23f, 77f) to Offset(30f, 70f), Offset(70f, 30f) to Offset(77f, 23f),
                )
                rays.forEach { (a, b) -> drawLine(p.sun, a * u, b * u, 4 * u, StrokeCap.Round) }
            }
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            T("26°", 46.sp, weight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            T("Ensolarado em Jundiaí", 14.sp, maxLines = 2)
            T("Máxima de 29°, mínima de 18°", 12.5.sp, p.muted, maxLines = 2)
        }
    }
}

@Composable
private fun MarketCard(state: CarState, modifier: Modifier) {
    val p = LocalPalette.current
    Column(
        modifier.clip(cardShape).background(p.surface).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        MarketRow("Ibovespa", state.ibov) { "%,d pts".format(Locale.forLanguageTag("pt-BR"), it.toLong()) }
        MarketRow("Dólar", state.usd) { "R$ " + "%.2f".format(Locale.forLanguageTag("pt-BR"), it) }
    }
}

@Composable
private fun MarketRow(label: String, data: List<Double>, format: (Double) -> String) {
    val p = LocalPalette.current
    if (data.size < 2) return
    val pct = (data.last() - data.first()) / data.first() * 100
    val up = pct >= 0
    val color = if (up) p.up else p.down
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            T(label, 13.sp, p.muted)
            T((if (up) "+" else "−") + "%.2f%%".format(Locale.forLanguageTag("pt-BR"), abs(pct)), 12.5.sp, color, FontWeight.Medium)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(format(data.last()), 18.sp, weight = FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f))
            Canvas(Modifier.width(64.dp).height(24.dp)) {
                val min = data.min(); val max = data.max(); val range = (max - min).takeIf { it > 0 } ?: 1.0
                val path = Path()
                data.forEachIndexed { i, v ->
                    val x = i / (data.size - 1f) * size.width
                    val y = (size.height - 2 - ((v - min) / range) * (size.height - 4)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

@Composable
private fun NewsStrip(modifier: Modifier) {
    val p = LocalPalette.current
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(8000); index = (index + 1) % newsItems.size } }
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).background(p.rail).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(CarIcons.News, null, tint = p.sky, modifier = Modifier.size(18.dp))
        Crossfade(index, Modifier.weight(1f), label = "news") { i -> T(newsItems[i], 14.sp, maxLines = 1) }
        T("exemplo", 12.sp, p.muted)
    }
}
