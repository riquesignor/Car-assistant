package com.example.carinterface.ui.car

import com.example.carinterface.data.SettingsStore
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val ptBR: Locale = Locale.forLanguageTag("pt-BR")

@Composable
fun CarApp(state: CarState, prefs: SettingsStore, actions: CarActions, onMic: () -> Unit) {
    val p = if (state.night) NightPalette else DayPalette

    LaunchedEffect(state.night) { prefs.putBoolean("night", state.night) }
    LaunchedEffect(state.replyStamp) {
        // fecha a folha depois de dar tempo de ler a resposta
        if (state.replyStamp > 0) { delay(6000); if (!state.listening && !state.thinking) state.closeVoice() }
    }
    LaunchedEffect(state.toastStamp) {
        if (state.toastStamp > 0) { delay(2200); state.toast = null }
    }

    // velocímetro só no início; nas outras telas fica um menu fino na lateral (no mapa, a velocidade vira um selo)
    val withDial = state.screen == Screen.Home || state.screen == Screen.Weather
    val fullscreen = state.screen == Screen.Media && state.videoFullscreen
    val compact = !withDial

    CompositionLocalProvider(LocalPalette provides p, LocalActions provides actions) {
        Box(
            Modifier
                .fillMaxSize()
                .background(p.bg)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(horizontal = if (compact) 8.dp else 14.dp, vertical = if (compact) 8.dp else 12.dp)
        ) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    fullscreen -> Unit
                    withDial -> Rail(state, onMic, Modifier.width(168.dp).fillMaxHeight())
                    else -> SideBar(state, onMic, Modifier.width(52.dp).fillMaxHeight())
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(
                        targetState = state.screen,
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(140)) },
                        label = "screen",
                    ) { screen ->
                        when (screen) {
                            Screen.Home -> HomeScreen(state)
                            Screen.Map -> MapScreen(state)
                            Screen.Media -> MediaScreen(state)
                            Screen.Settings -> SettingsScreen(state, prefs)
                            Screen.Music -> MusicScreen(state)
                            Screen.Weather -> WeatherScreen(state)
                        }
                    }
                    // ligação aparece por cima nas outras telas; no mapa ela fica no painel lateral
                    if (state.screen != Screen.Map) {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = state.call != null,
                            enter = fadeIn() + slideInVertically { -it },
                            exit = fadeOut(),
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp).width(360.dp),
                        ) { CallCard(state) }
                    }
                    VoiceSheet(state, Modifier.align(Alignment.BottomCenter))
                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.toast != null,
                        enter = fadeIn() + slideInVertically { -it },
                        exit = fadeOut(),
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                    ) {
                        Box(
                            Modifier.clip(RoundedCornerShape(50)).background(p.text)
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) { T(state.toast ?: "", 14.sp, p.bg, FontWeight.Medium) }
                    }
                }
            }
        }
    }
}

/* ---------------- Coluna do velocímetro ---------------- */

@Composable
private fun Rail(state: CarState, onMic: () -> Unit, modifier: Modifier) {
    val p = LocalPalette.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() } }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Dial(state.speed, state.listening, onMic)
        Spacer(Modifier.height(14.dp))
        T(SimpleDateFormat("HH:mm", ptBR).format(Date(now)), 24.sp, weight = FontWeight.Medium)
        T(SimpleDateFormat("EEE, d 'de' MMM", ptBR).format(Date(now)), 13.sp, p.muted)
        Spacer(Modifier.weight(1f))
        NavButtons(state, vertical = false, modifier = Modifier.fillMaxWidth())
    }
}

/** Menu fino na lateral esquerda, centralizado, com o microfone embaixo. */
@Composable
private fun SideBar(state: CarState, onMic: () -> Unit, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        NavButtons(state, vertical = true)
        Spacer(Modifier.weight(1f))
        MicButton(state.listening, onMic, Modifier, small = true)
    }
}

/** Velocímetro analógico com o botão de voz no espaço vazio de baixo. */
@Composable
private fun Dial(speed: Float, listening: Boolean, onMic: () -> Unit) {
    val p = LocalPalette.current
    val animated by animateFloatAsState(speed, spring(stiffness = Spring.StiffnessVeryLow), label = "speed")

    // ao abrir, o ponteiro varre até o fim e volta, como no painel de um carro antigo
    val sweep = remember { Animatable(0f) }
    var sweeping by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        sweep.animateTo(MAX_SPEED, tween(750, easing = FastOutSlowInEasing))
        sweep.animateTo(0f, tween(750, easing = FastOutSlowInEasing))
        sweeping = false
    }
    val shown = if (sweeping) sweep.value else animated

    Box(Modifier.size(146.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.minDimension / 200f
            val c = center
            var v = 0
            while (v <= MAX_SPEED.toInt()) {
                val major = v % 20 == 0
                val a = Math.toRadians(135.0 + 270.0 * v / MAX_SPEED)
                val r1 = 97f * s
                val r2 = (if (major) 91f else 93.5f) * s
                drawLine(
                    color = if (major) p.text.copy(alpha = .7f) else p.muted.copy(alpha = .4f),
                    start = Offset(c.x + r1 * cos(a).toFloat(), c.y + r1 * sin(a).toFloat()),
                    end = Offset(c.x + r2 * cos(a).toFloat(), c.y + r2 * sin(a).toFloat()),
                    strokeWidth = (if (major) 2.2f else 1.4f) * s,
                    cap = StrokeCap.Round,
                )
                v += 10
            }
            val r = 84f * s
            val topLeft = Offset(c.x - r, c.y - r)
            val arcSize = Size(2 * r, 2 * r)
            val stroke = Stroke(width = 9f * s, cap = StrokeCap.Round)
            drawArc(color = p.surface2, startAngle = 135f, sweepAngle = 270f, useCenter = false, topLeft = topLeft, size = arcSize, style = stroke)
            val frac = (shown / MAX_SPEED).coerceIn(0f, 1f)
            if (frac > 0.002f) {
                drawArc(color = p.needle.copy(alpha = .25f), startAngle = 135f, sweepAngle = 270f * frac, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(width = 16f * s, cap = StrokeCap.Round))
                drawArc(color = p.needle, startAngle = 135f, sweepAngle = 270f * frac, useCenter = false, topLeft = topLeft, size = arcSize, style = stroke)
            }
            val a = Math.toRadians(135.0 + 270.0 * frac)
            val tip = Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat())
            drawCircle(p.needle, 6.5f * s, tip)
            drawCircle(p.text, 3.8f * s, tip)
        }
        androidx.compose.foundation.layout.Column(
            Modifier.align(Alignment.Center).padding(bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            T("${shown.roundToInt()}", 44.sp, weight = FontWeight.Medium)
            T("km/h", 13.sp, p.muted)
        }
        MicButton(listening, onMic, Modifier.align(Alignment.BottomCenter).offset(y = 8.dp), small = true)
    }
}

@Composable
fun MicButton(listening: Boolean, onClick: () -> Unit, modifier: Modifier, small: Boolean = false) {
    val outer = if (small) 64.dp else 84.dp
    val inner = if (small) 50.dp else 64.dp
    val p = LocalPalette.current
    val pulse = rememberInfiniteTransition(label = "pulse")
    val halo by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "halo")
    Box(modifier.size(outer), contentAlignment = Alignment.Center) {
        if (listening) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(p.needle.copy(alpha = .45f * (1 - halo)), radius = size.minDimension / 2 * (0.75f + 0.25f * halo))
            }
        }
        Box(
            Modifier
                .size(inner)
                .clip(CircleShape)
                .background(p.bg)
                .padding(4.dp)
                .clip(CircleShape)
                .background(p.needle)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(CarIcons.Mic, "Falar com o assistente", tint = p.needleInk, modifier = Modifier.size(if (small) 22.dp else 26.dp))
        }
    }
}

/* ---------------- Folha do assistente ---------------- */

private val suggestions = listOf(
    "Ir para casa" to "navegar para casa",
    "Tocar Djavan" to "tocar Djavan",
    "Clima" to "como está o clima",
    "Agenda" to "qual meu próximo compromisso",
    "Dólar hoje" to "quanto está o dólar",
    "Notícias" to "quais as notícias",
)

@Composable
private fun VoiceSheet(state: CarState, modifier: Modifier) {
    val p = LocalPalette.current
    AnimatedVisibility(
        visible = state.voiceOpen,
        enter = fadeIn() + slideInVertically { it / 3 },
        exit = fadeOut() + slideOutVertically { it / 3 },
        modifier = modifier.fillMaxWidth(),
    ) {
        val actions = LocalActions.current
        var text by remember { mutableStateOf("") }
        val submit = {
            if (text.isNotBlank()) { actions.command(text); text = "" }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(p.glass)
                .border(1.dp, p.line, RoundedCornerShape(26.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Bars(state.listening || state.thinking)
                T(
                    when {
                        state.listening -> "Ouvindo"
                        state.thinking -> "Pensando…"
                        state.heard != null -> if (state.usingAi) "Quinta-feira (Gemini)" else "Quinta-feira"
                        else -> "Diga “Quinta-feira”, toque no microfone ou digite"
                    },
                    14.sp, p.muted,
                )
                Spacer(Modifier.weight(1f))
                RoundIcon(CarIcons.Close, "Fechar assistente", { state.closeVoice() }, 30.dp, 16.dp, p.surface2, p.muted, null)
            }
            Spacer(Modifier.height(8.dp))
            T(state.heard?.let { "“$it”" } ?: "Fale um comando ou escolha um abaixo.", 22.sp, weight = FontWeight.Medium)
            state.reply?.let {
                Spacer(Modifier.height(4.dp))
                T(it, 15.sp, p.muted)
            }
            if (state.heard == null) {
                Spacer(Modifier.height(12.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestions.forEach { (label, cmd) -> Chip(label, { actions.command(cmd) }) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = TextStyle(color = p.text, fontSize = 15.sp),
                    cursorBrush = SolidColor(p.sky),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit() }),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.surface)
                                .border(1.dp, p.line, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (text.isEmpty()) T("Ou digite aqui", 15.sp, p.muted)
                            inner()
                        }
                    },
                )
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(p.text).clickable { submit() },
                    contentAlignment = Alignment.Center,
                ) { Icon(CarIcons.Send, "Enviar comando", tint = p.bg, modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

/** Barrinhas que mexem enquanto o microfone escuta. */
@Composable
private fun Bars(active: Boolean) {
    val p = LocalPalette.current
    val t = rememberInfiniteTransition(label = "bars")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "phase")
    Row(Modifier.height(18.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(5) { i ->
            val h = if (active) {
                val x = ((phase + i * 0.13f) % 1f)
                5f + 13f * (if (x < .5f) x * 2 else (1 - x) * 2)
            } else 6f
            Box(Modifier.width(4.dp).height(h.dp).clip(RoundedCornerShape(2.dp)).background(p.needle))
        }
    }
}
