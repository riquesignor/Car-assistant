package com.example.carinterface.ui.car

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate as rotateModifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

private val glassShape = RoundedCornerShape(22.dp)

@Composable
fun MapScreen(state: CarState) {
    val p = LocalPalette.current
    val progress = remember { Animatable(0f) }
    LaunchedEffect(state.routeStamp) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
    }
    val route = state.route

    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)).background(p.mapLand)) {
        MapArt(Modifier.fillMaxSize(), showRoute = route != null, routeProgress = progress.value, car = Offset(320f, 370f))

        if (route != null) {
            Maneuver(Modifier.align(Alignment.TopStart).padding(12.dp))
            Eta(state, route, Modifier.align(Alignment.BottomStart).padding(12.dp))
        } else {
            EmptyCard(state, Modifier.align(if (state.anyPanel) Alignment.BottomStart else Alignment.Center).padding(12.dp))
        }

        Column(
            Modifier.align(Alignment.BottomEnd).padding(12.dp).width(262.dp).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
        ) {
            PanelVisibility(state.showMusic) { MusicFloat(state) }
            PanelVisibility(state.showWeather) { WeatherFloat(state) }
            PanelVisibility(state.callName != null) { CallFloat(state) }
        }
    }
}

@Composable
private fun PanelVisibility(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInHorizontally { it / 4 },
        exit = fadeOut() + slideOutHorizontally { it / 4 },
    ) { content() }
}

@Composable
private fun Maneuver(modifier: Modifier) {
    val p = LocalPalette.current
    Row(
        modifier.clip(RoundedCornerShape(20.dp)).background(p.needle).padding(start = 14.dp, end = 18.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(CarIcons.Turn, null, tint = p.needleInk, modifier = Modifier.size(34.dp))
        Column {
            T("200 m", 24.sp, p.needleInk, FontWeight.Bold)
            T("Vire à direita na Av. Brasil", 14.sp, p.needleInk, FontWeight.Medium)
        }
    }
}

@Composable
private fun Eta(state: CarState, route: Route, modifier: Modifier) {
    val p = LocalPalette.current
    val arrive = SimpleDateFormat("HH:mm", Locale.forLanguageTag("pt-BR")).format(Date(System.currentTimeMillis() + route.minutes * 60_000L))
    Row(
        modifier.widthIn(max = 380.dp).clip(RoundedCornerShape(20.dp)).background(p.glass).padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column {
            T(arrive, 26.sp, weight = FontWeight.Medium)
            T("chegada", 12.5.sp, p.muted)
        }
        Column(Modifier.weight(1f, fill = false)) {
            T(route.dest, 14.sp, weight = FontWeight.Medium, maxLines = 1)
            T("${km(route.km)} km, ${route.minutes} min", 14.sp, p.muted, maxLines = 1)
        }
        Box(
            Modifier.clip(RoundedCornerShape(14.dp)).background(p.surface2).clickable { state.endRoute() }
                .padding(horizontal = 16.dp, vertical = 11.dp)
        ) { T("Encerrar", 14.sp, weight = FontWeight.Medium) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyCard(state: CarState, modifier: Modifier) {
    val p = LocalPalette.current
    val centered = !state.anyPanel
    Column(
        modifier.width(if (centered) 340.dp else 300.dp).clip(RoundedCornerShape(24.dp)).background(p.glass).padding(horizontal = 22.dp, vertical = 20.dp),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        T("Para onde vamos?", 21.sp, weight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        androidx.compose.material3.Text(
            "Toque no microfone e diga o destino, ou escolha um lugar.",
            color = p.muted, fontSize = 14.sp, lineHeight = 19.sp,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        )
        Spacer(Modifier.height(14.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Casa", "Trabalho", "Aeroporto").forEach { Chip(it, { state.startRoute(it) }) }
        }
    }
}

@Composable
private fun MusicFloat(state: CarState) {
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxWidth().clip(glassShape).background(p.glass).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AlbumArt(Modifier.size(46.dp), 12)
            Column(Modifier.weight(1f)) {
                T(state.track.title, 16.sp, weight = FontWeight.Medium, maxLines = 1)
                T(state.track.artist, 13.sp, p.muted, maxLines = 1)
            }
            RoundIcon(CarIcons.Close, "Fechar música", { state.showMusic = false }, 30.dp, 16.dp, p.surface2, p.muted, null)
        }
        ProgressLine(state.trackPos / state.track.length.toFloat(), p.surface2, p.needle, Modifier.fillMaxWidth())
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Transport(state, p.text, p.text, p.bg) }
    }
}

@Composable
private fun WeatherFloat(state: CarState) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(glassShape).background(p.glass).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(CarIcons.Sun, null, tint = p.sun, modifier = Modifier.size(36.dp))
        Column(Modifier.weight(1f)) {
            T("26°", 26.sp, weight = FontWeight.Medium)
            T("Ensolarado em Jundiaí", 13.sp, p.muted, maxLines = 1)
        }
        RoundIcon(CarIcons.Close, "Fechar clima", { state.showWeather = false }, 30.dp, 16.dp, p.surface2, p.muted, null)
    }
}

@Composable
private fun CallFloat(state: CarState) {
    val p = LocalPalette.current
    val name = state.callName ?: return
    Column(
        Modifier.fillMaxWidth().clip(glassShape).background(p.glass).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(p.sky), contentAlignment = Alignment.Center) {
                T(name.take(1).uppercase(), 20.sp, p.bg, FontWeight.Bold)
            }
            Column {
                T(name, 18.sp, weight = FontWeight.Medium, maxLines = 1)
                T(formatSeconds(state.callSeconds), 14.sp, p.up)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CallButton(CarIcons.MicOff, "Silenciar microfone", if (state.muted) p.sky else p.surface2, if (state.muted) p.bg else p.text) { state.muted = !state.muted }
            CallButton(CarIcons.Speaker, "Alto-falante", if (state.speaker) p.sky else p.surface2, if (state.speaker) p.bg else p.text) { state.speaker = !state.speaker }
            CallButton(CarIcons.Phone, "Encerrar chamada", p.down, Color.White, rotate = true) { state.endCall(); state.showToast("Chamada encerrada") }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.CallButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    bg: Color,
    fg: Color,
    rotate: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(14.dp)).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = fg, modifier = Modifier.size(22.dp).then(if (rotate) Modifier.rotateIcon() else Modifier))
    }
}

private fun Modifier.rotateIcon(): Modifier = this.rotateModifier(135f)

/* ---------------- Arte do mapa (ilustração, não é um mapa real) ---------------- */

private class MapGeometry {
    private val xs = listOf(0f, 60f, 150f, 240f, 420f, 510f, 600f, 680f)
    private val ys = listOf(0f, 50f, 210f, 370f, 400f)
    val blocks: List<Rect> = buildList {
        for (i in 0 until xs.size - 1) for (j in 0 until ys.size - 1) {
            val w = xs[i + 1] - xs[i] - 18f
            val h = ys[j + 1] - ys[j] - 18f
            if (w >= 10f && h >= 10f) add(Rect(Offset(xs[i] + 9f, ys[j] + 9f), Size(w, h)))
        }
    }
    val minor: List<Pair<Offset, Offset>> =
        listOf(60f, 150f, 240f, 420f, 510f, 600f).map { Offset(it, 0f) to Offset(it, 400f) } +
            listOf(50f, 210f, 370f).map { Offset(0f, it) to Offset(680f, it) }
    val water = Path().apply { moveTo(-20f, 300f); cubicTo(120f, 262f, 220f, 338f, 360f, 310f); cubicTo(500f, 282f, 560f, 250f, 700f, 290f) }
    val major = listOf(
        Path().apply { moveTo(-10f, 182f); cubicTo(150f, 172f, 260f, 124f, 420f, 130f); cubicTo(580f, 136f, 620f, 162f, 700f, 122f) },
        Path().apply { moveTo(306f, -10f); cubicTo(292f, 120f, 332f, 222f, 320f, 410f) },
    )
    val route = Path().apply {
        moveTo(320f, 384f); cubicTo(330f, 300f, 300f, 222f, 302f, 152f)
        cubicTo(320f, 132f, 380f, 128f, 420f, 130f); cubicTo(460f, 132f, 500f, 140f, 510f, 136f); lineTo(510f, 50f)
    }
    val routeLength: Float = PathMeasure().run { setPath(route, false); length }
}

private data class MapLabel(val text: String, val x: Float, val y: Float, val angle: Float)

private val mapLabels = listOf(
    MapLabel("Av. Brasil", 120f, 152f, -6f),
    MapLabel("Rio Jundiaí", 96f, 281f, 6f),
    MapLabel("Parque da Cidade", 492f, 104f, 0f),
    MapLabel("Rua Barão", 336f, 250f, 86f),
)

@Composable
fun MapArt(modifier: Modifier, showRoute: Boolean, routeProgress: Float, car: Offset) {
    val p = LocalPalette.current
    val geo = remember { MapGeometry() }
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        // como o "slice" do SVG: cobre a área inteira mantendo a proporção 680×400
        val sc = max(size.width / 680f, size.height / 400f)
        val dx = (size.width - 680f * sc) / 2f
        val dy = (size.height - 400f * sc) / 2f
        withTransform({ translate(dx, dy); scale(sc, sc, Offset.Zero) }) {
            drawRect(p.mapLand, size = Size(680f, 400f))
            geo.blocks.forEach { drawRoundRect(p.mapBlock, it.topLeft, it.size, CornerRadius(6f)) }
            drawOval(p.mapPark, Offset(452f, 52f), Size(160f, 130f))
            drawPath(geo.water, p.mapWater, style = Stroke(34f, cap = StrokeCap.Round))
            geo.minor.forEach { (a, b) -> drawLine(p.mapRoadEdge, a, b, 10f) }
            geo.minor.forEach { (a, b) -> drawLine(p.mapRoad, a, b, 7f) }
            geo.major.forEach { drawPath(it, p.mapMajorEdge, style = Stroke(19f, cap = StrokeCap.Round)) }
            geo.major.forEach { drawPath(it, p.mapMajor, style = Stroke(14f, cap = StrokeCap.Round)) }

            val style = TextStyle(color = p.mapLabel, fontSize = (13f / (density * fontScale)).sp, fontWeight = FontWeight.Medium)
            mapLabels.forEach { l ->
                rotate(l.angle, Offset(l.x, l.y)) { drawText(measurer, l.text, Offset(l.x, l.y), style) }
            }

            if (showRoute && routeProgress > 0f) {
                val seg = Path()
                PathMeasure().apply { setPath(geo.route, false); getSegment(0f, geo.routeLength * routeProgress, seg, true) }
                drawPath(seg, p.needle.copy(alpha = .22f), style = Stroke(18f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(seg, p.needle, style = Stroke(7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                if (routeProgress > 0.98f) {
                    val pin = Offset(510f, 50f)
                    drawCircle(p.needle.copy(alpha = .22f), 18f, pin)
                    drawCircle(p.needle, 9f, pin)
                    drawCircle(Color.White, 9f, pin, style = Stroke(3f))
                }
            }
            drawCircle(p.sky.copy(alpha = .22f), 18f, car)
            drawCircle(p.sky, 9f, car)
            drawCircle(Color.White, 9f, car, style = Stroke(3f))
        }
    }
}
