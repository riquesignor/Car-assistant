package com.example.carinterface.ui.car

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.carinterface.data.AgendaEvent
import java.text.SimpleDateFormat
import java.util.Date
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.carinterface.data.Quote
import com.example.carinterface.data.Weather
import com.example.carinterface.data.WeatherKind
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

private val cardShape = RoundedCornerShape(26.dp)
private val ptBR: Locale = Locale.forLanguageTag("pt-BR")

@Composable
fun HomeScreen(state: CarState) {
    Box(Modifier.fillMaxSize()) {
        HomeContent(state)
        AgendaSheet(state, Modifier.align(Alignment.TopEnd).padding(top = 46.dp))
    }
}

@Composable
private fun HomeContent(state: CarState) {
    Column(Modifier.fillMaxSize()) {
        TopBar(state)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MapCard(state, Modifier.weight(1.15f).fillMaxHeight())
            Column(Modifier.weight(2f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MusicCard(state, Modifier.weight(1f).fillMaxWidth())
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WeatherCard(state, Modifier.weight(1f).fillMaxHeight())
                    MarketCard(state, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        NewsStrip(state, Modifier.fillMaxWidth().height(36.dp))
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
        Spacer(Modifier.width(8.dp))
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
        AgendaPill(state)
        Spacer(Modifier.width(8.dp))
        RoundIcon(if (state.night) CarIcons.Sun else CarIcons.Moon, "Alternar modo dia e noite", { state.night = !state.night })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapCard(state: CarState, modifier: Modifier) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    Box(modifier.clip(cardShape).background(p.surface)) {
        if (state.gpsAllowed) LiveMap(state, interactive = false, modifier = Modifier.fillMaxSize())
        // toque no cartão abre o mapa grande (por cima do mapa, que não recebe toques aqui)
        Box(Modifier.fillMaxSize().clickable { state.screen = Screen.Map })
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to p.surface))
                .padding(start = 14.dp, end = 14.dp, top = 40.dp, bottom = 14.dp)
        ) {
            val r = state.route
            T(
                when {
                    !state.gpsAllowed -> "Localização desligada"
                    r != null -> "${r.dest}, ${minutes(state.remainingS)}"
                    else -> "Para onde vamos?"
                },
                19.sp, weight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(start = 2.dp),
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!state.gpsAllowed) Chip("Permitir", { actions.requestPermissions() })
                else {
                    Chip("Casa", { actions.navigate("Casa") })
                    Chip("Trabalho", { actions.navigate("Trabalho") })
                }
            }
        }
    }
}

@Composable
private fun MusicCard(state: CarState, modifier: Modifier) {
    val actions = LocalActions.current
    val np = state.nowPlaying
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
                AlbumArt(Modifier.size(62.dp), 16, np?.art)
                Column(Modifier.weight(1f)) {
                    when {
                        !state.mediaAccess -> {
                            T("Ligue o controle de música", 19.sp, Color.White, FontWeight.Medium, maxLines = 1)
                            T("Toque aqui e ative o Car interface", 14.sp, Color.White.copy(alpha = .75f), maxLines = 1,
                                modifier = Modifier.clickable { actions.requestMediaAccess() })
                        }
                        np == null -> {
                            T("Nada tocando", 19.sp, Color.White, FontWeight.Medium, maxLines = 1)
                            T("Diga “tocar” e o nome da música", 14.sp, Color.White.copy(alpha = .75f), maxLines = 1)
                        }
                        else -> {
                            T(np.title, 19.sp, Color.White, FontWeight.Medium, maxLines = 1)
                            T(listOfNotNull(np.artist.ifBlank { null }, np.app).joinToString(" · "), 14.sp, Color.White.copy(alpha = .75f), maxLines = 1)
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                SeekBar(state.positionMs, np?.durationMs ?: 0, Color.White.copy(alpha = .22f), Color.White, Modifier.weight(1f), showTimes = np != null)
                if (!state.mediaAccess) {
                    Chip("Ativar", { actions.requestMediaAccess() })
                } else {
                    Transport(state, Color.White, Color.White, Color(0xFF1C1030))
                }
            }
        }
    }
}

@Composable
fun AlbumArt(modifier: Modifier, radius: Int, art: ImageBitmap? = null) {
    if (art != null) {
        Image(art, null, modifier.clip(RoundedCornerShape(radius.dp)), contentScale = ContentScale.Crop)
        return
    }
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
private fun WeatherCard(state: CarState, modifier: Modifier) {
    val p = LocalPalette.current
    val w = state.weather
    val actions = LocalActions.current
    Box(modifier.clip(cardShape).background(p.surface).clickable { actions.openWeather() }) {
        WeatherGlyph(w, Modifier.size(86.dp).align(Alignment.TopEnd).offset(x = 10.dp, y = (-10).dp))
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            if (w == null) {
                T("--°", 46.sp, weight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                T(if (state.gpsAllowed) "Carregando o clima…" else "Clima precisa da localização", 14.sp, maxLines = 2)
            } else {
                T("${w.tempC}°", 46.sp, weight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                T(w.description + (w.city?.let { " em $it" } ?: ""), 14.sp, maxLines = 2)
                T("Máxima de ${w.maxC}°, mínima de ${w.minC}°", 12.5.sp, p.muted, maxLines = 2)
            }
        }
    }
}

/** Desenho do clima: sol, lua, nuvem, chuva ou raio. */
@Composable
fun WeatherGlyph(w: Weather?, modifier: Modifier) {
    val p = LocalPalette.current
    val spin = rememberInfiniteTransition(label = "sun")
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(40_000, easing = LinearEasing)), label = "rays")
    val kind = w?.kind ?: WeatherKind.Cloudy
    val day = w?.isDay ?: true
    val cloudColor = p.muted
    Canvas(modifier) {
        val u = size.minDimension / 100f
        fun sun(cx: Float, cy: Float, r: Float) {
            val c = Offset(cx * u, cy * u)
            drawCircle(p.sun, r * u, c)
            rotate(angle, c) {
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val s = Offset(c.x + (r + 8) * u * kotlin.math.cos(a).toFloat(), c.y + (r + 8) * u * kotlin.math.sin(a).toFloat())
                    val e = Offset(c.x + (r + 16) * u * kotlin.math.cos(a).toFloat(), c.y + (r + 16) * u * kotlin.math.sin(a).toFloat())
                    drawLine(p.sun, s, e, 4 * u, StrokeCap.Round)
                }
            }
        }
        fun moon(cx: Float, cy: Float, r: Float) {
            drawCircle(p.sun, r * u, Offset(cx * u, cy * u))
            drawCircle(p.surface, r * u * .85f, Offset((cx + r * .45f) * u, (cy - r * .35f) * u))
        }
        fun cloud(color: Color) {
            drawCircle(color, 16 * u, Offset(38 * u, 58 * u))
            drawCircle(color, 21 * u, Offset(56 * u, 50 * u))
            drawCircle(color, 14 * u, Offset(72 * u, 60 * u))
            drawRoundRect(color, Offset(24 * u, 58 * u), Size(62 * u, 16 * u), androidx.compose.ui.geometry.CornerRadius(8 * u))
        }
        when (kind) {
            WeatherKind.Clear -> if (day) sun(50f, 50f, 20f) else moon(50f, 50f, 22f)
            WeatherKind.Cloudy, WeatherKind.Fog -> {
                if (day) sun(34f, 36f, 13f) else moon(34f, 36f, 13f)
                cloud(cloudColor)
                if (kind == WeatherKind.Fog) for (y in listOf(84f, 92f)) drawLine(cloudColor, Offset(26 * u, y * u), Offset(84 * u, y * u), 4 * u, StrokeCap.Round)
            }
            WeatherKind.Rain, WeatherKind.Snow -> {
                cloud(cloudColor)
                for (x in listOf(36f, 52f, 68f)) {
                    if (kind == WeatherKind.Rain) drawLine(p.sky, Offset(x * u, 80 * u), Offset((x - 4) * u, 92 * u), 4 * u, StrokeCap.Round)
                    else drawCircle(Color.White, 3.5f * u, Offset(x * u, 86 * u))
                }
            }
            WeatherKind.Storm -> {
                cloud(cloudColor)
                val bolt = Path().apply { moveTo(56 * u, 74 * u); lineTo(46 * u, 88 * u); lineTo(54 * u, 88 * u); lineTo(48 * u, 100 * u) }
                drawPath(bolt, p.sun, style = Stroke(4 * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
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
        if (state.ibov == null && state.usd == null) {
            T("Cotações", 13.sp, p.muted)
            T(if (state.marketError) "Sem conexão com o mercado" else "Carregando…", 15.sp, maxLines = 2)
        } else {
            MarketRow("Ibovespa", state.ibov) { "%,d pts".format(ptBR, it.toLong()) }
            MarketRow("Dólar", state.usd) { "R$ " + "%.2f".format(ptBR, it) }
        }
    }
}

@Composable
private fun MarketRow(label: String, q: Quote?, format: (Double) -> String) {
    val p = LocalPalette.current
    if (q == null) {
        Column { T(label, 13.sp, p.muted); T("--", 18.sp, weight = FontWeight.Medium) }
        return
    }
    val pct = q.changePct
    val up = pct >= 0
    val color = if (up) p.up else p.down
    val data = q.series
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            T(label, 13.sp, p.muted)
            T((if (up) "+" else "−") + "%.2f%%".format(ptBR, abs(pct)), 12.5.sp, color, FontWeight.Medium)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(format(q.price), 18.sp, weight = FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f))
            if (data.size >= 2) Canvas(Modifier.width(64.dp).height(24.dp)) {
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
private fun NewsStrip(state: CarState, modifier: Modifier) {
    val p = LocalPalette.current
    val items = state.news
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(items) {
        index = 0
        while (items.size > 1) { delay(8000); index = (index + 1) % items.size }
    }
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).background(p.rail).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(CarIcons.News, null, tint = p.sky, modifier = Modifier.size(18.dp))
        Crossfade(if (items.isEmpty()) -1 else index, Modifier.weight(1f), label = "news") { i ->
            T(items.getOrNull(i) ?: "Carregando as notícias…", 14.sp, maxLines = 1)
        }
        T("g1", 12.sp, p.muted)
    }
}

/* ---------------- Agenda ---------------- */

private fun whenText(e: AgendaEvent): String {
    val now = Calendar.getInstance()
    val c = Calendar.getInstance().apply { timeInMillis = e.beginMs }
    val days = ((c.apply { set(Calendar.HOUR_OF_DAY, 12) }.timeInMillis -
        Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 12) }.timeInMillis) / 86_400_000L).toInt()
    val time = SimpleDateFormat("HH:mm", ptBR).format(Date(e.beginMs))
    val day = when (days) {
        0 -> "Hoje"
        1 -> "Amanhã"
        in 2..6 -> SimpleDateFormat("EEEE", ptBR).format(Date(e.beginMs)).replaceFirstChar { it.uppercase() }
        else -> SimpleDateFormat("d 'de' MMM", ptBR).format(Date(e.beginMs))
    }
    if (e.beginMs <= now.timeInMillis && !e.allDay) return "Agora"
    return if (e.allDay) day else "$day, $time"
}

/** Pílula no topo com o próximo compromisso. Toque abre a lista. */
@Composable
private fun AgendaPill(state: CarState) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    val next = state.events.firstOrNull()
    Row(
        Modifier
            .height(38.dp)
            .widthIn(max = 300.dp)
            .clip(RoundedCornerShape(50))
            .background(if (state.showAgenda) p.surface2 else p.surface)
            .border(1.dp, p.line, RoundedCornerShape(50))
            .clickable {
                if (!state.calendarAllowed) actions.requestPermissions()
                else { actions.refreshAgenda(); state.showAgenda = !state.showAgenda }
            }
            .padding(start = 12.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(CarIcons.Calendar, null, tint = p.sun, modifier = Modifier.size(18.dp))
        when {
            !state.calendarAllowed -> T("Ver agenda", 14.sp, weight = FontWeight.Medium, maxLines = 1)
            next == null -> T("Agenda livre", 14.sp, p.muted, FontWeight.Medium, maxLines = 1)
            else -> {
                T(whenText(next), 14.sp, p.sun, FontWeight.Medium, maxLines = 1)
                T(next.title, 14.sp, weight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun AgendaSheet(state: CarState, modifier: Modifier) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    androidx.compose.animation.AnimatedVisibility(
        visible = state.showAgenda,
        enter = fadeIn() + slideInVertically { -it / 4 },
        exit = fadeOut() + slideOutVertically { -it / 4 },
        modifier = modifier,
    ) {
        Column(
            Modifier
                .width(380.dp)
                .heightIn(max = 300.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(p.glass)
                .border(1.dp, p.line, RoundedCornerShape(22.dp))
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Próximos compromissos", 16.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
                RoundIcon(CarIcons.Close, "Fechar agenda", { state.showAgenda = false }, 30.dp, 16.dp, p.surface2, p.muted, null)
            }
            Spacer(Modifier.height(6.dp))
            if (state.events.isEmpty()) T("Nada nos próximos 14 dias.", 14.sp, p.muted)
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.events.forEach { e ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.surface).padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            T(e.title, 15.sp, weight = FontWeight.Medium, maxLines = 1)
                            T(whenText(e) + (e.location?.let { " · $it" } ?: ""), 12.5.sp, p.muted, maxLines = 1)
                        }
                        val loc = e.location
                        if (loc != null) Chip("Ir", { state.showAgenda = false; actions.navigate(loc) })
                    }
                }
            }
        }
    }
}
