package com.example.carinterface.ui.car

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.Normalizer
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

const val MAX_SPEED = 140f
const val MOVING_KMH = 5f   // acima disso o vídeo trava

enum class Screen { Home, Map, Media, Settings }

data class Track(val title: String, val artist: String, val length: Int)
data class Route(val dest: String, val km: Double, val minutes: Int)

private val queue = listOf(
    Track("Wind of Change", "Scorpions", 313),
    Track("Drive", "The Cars", 235),
    Track("Oceano", "Djavan", 288),
)

val newsItems = listOf(
    "Trânsito lento na Marginal por obras na pista expressa.",
    "Previsão de chuva forte para o fim da tarde na região.",
    "Rodovia dos Bandeirantes com fluxo normal nos dois sentidos.",
)

/**
 * Estado da tela do carro. Por enquanto os comandos usam regras simples de texto;
 * o próximo passo é trocar [handle] pelo GeminiProvider com as ferramentas de CarTools.
 */
class CarState {
    var screen by mutableStateOf(Screen.Home)
    var night by mutableStateOf(true)
    var speed by mutableFloatStateOf(0f)
    var userName by mutableStateOf("")

    var route by mutableStateOf<Route?>(null)
    var routeStamp by mutableIntStateOf(0)

    var showMusic by mutableStateOf(false)
    var showWeather by mutableStateOf(false)

    var callName by mutableStateOf<String?>(null)
    var callSeconds by mutableIntStateOf(0)
    var muted by mutableStateOf(false)
    var speaker by mutableStateOf(false)

    var track by mutableStateOf(queue[0])
    var trackPos by mutableIntStateOf(74)
    var playing by mutableStateOf(true)
    private var queueIndex = 0

    var voiceOpen by mutableStateOf(false)
    var listening by mutableStateOf(false)
    var heard by mutableStateOf<String?>(null)
    var reply by mutableStateOf<String?>(null)
    var replyStamp by mutableIntStateOf(0)

    var toast by mutableStateOf<String?>(null)
    var toastStamp by mutableIntStateOf(0)

    // dados simulados de mercado
    val ibov = mutableStateListOf<Double>()
    val usd = mutableStateListOf<Double>()

    val moving: Boolean get() = speed > MOVING_KMH
    val anyPanel: Boolean get() = showMusic || showWeather || callName != null

    init {
        var a = 128_400.0
        var b = 5.42
        repeat(24) {
            a += (Random.nextDouble() - .45) * 160
            b += (Random.nextDouble() - .5) * 0.011
            ibov += a
            usd += b
        }
    }

    /** Chamado a cada segundo. */
    fun tick(second: Long) {
        if (playing) {
            trackPos++
            if (trackPos >= track.length) skip(1)
        }
        if (callName != null) callSeconds++
        if (second % 4 == 0L) {
            ibov.add(ibov.last() + (Random.nextDouble() - .5) * 160); ibov.removeAt(0)
            usd.add(usd.last() + (Random.nextDouble() - .5) * 0.011); usd.removeAt(0)
        }
    }

    fun skip(delta: Int) {
        queueIndex = (queueIndex + delta + queue.size) % queue.size
        track = queue[queueIndex]
        trackPos = 0
        playing = true
    }

    fun showToast(msg: String) {
        toast = msg
        toastStamp++
    }

    fun startRoute(dest: String): Route {
        val r = estimate(dest)
        route = r
        routeStamp++
        screen = Screen.Map
        return r
    }

    fun endRoute() { route = null }

    fun startCall(name: String) {
        callName = name
        callSeconds = 0
        muted = false
        speaker = false
        screen = Screen.Map
    }

    fun endCall() { callName = null }

    fun openVoice() {
        voiceOpen = true
        heard = null
        reply = null
    }

    fun closeVoice() {
        voiceOpen = false
        listening = false
        heard = null
        reply = null
    }

    private fun estimate(dest: String): Route {
        val known = mapOf("casa" to (6.8 to 12), "trabalho" to (14.2 to 25), "aeroporto" to (18.7 to 32))
        known[normalize(dest)]?.let { return Route(dest, it.first, it.second) }
        var h = 0L
        dest.forEach { h = (h * 31 + it.code) and 0xFFFFFFFFL }
        val km = (20 + h % 170) / 10.0
        return Route(dest, km, max(3, (km * 1.6 + 2).roundToInt()))
    }

    /** Interpreta um comando e devolve a resposta para falar. */
    fun handle(input: String): String {
        val raw = input.trim()
        if (raw.isEmpty()) return ""
        val t = normalize(raw)
        val inMap = screen == Screen.Map

        // pega o trecho final do texto original (com acentos e maiúsculas)
        fun tail(group: String): String {
            val piece = if (t.length == raw.length) raw.substring(raw.length - group.length) else group
            return piece.trim().replaceFirstChar { it.uppercase() }
        }
        fun done(text: String): String {
            heard = raw
            reply = text
            replyStamp++
            voiceOpen = true
            listening = false
            return text
        }
        fun find(pattern: String) = Regex(pattern).find(t)
        fun has(pattern: String) = Regex(pattern).containsMatchIn(t)

        if (has("""\b(encerrar|cancelar|parar)\s+(a\s+)?(rota|navegacao)\b""")) {
            endRoute(); return done("Rota encerrada.")
        }
        if (has("""\b(desligar|desliga|desligue|encerrar)\b.*\b(chamada|ligacao)\b""") || has("""^(desligar|desliga|desligue)$""")) {
            endCall(); return done("Chamada encerrada.")
        }
        find("""\b(?:navegar|navegue|me leva|levar|ir|vamos|rota)\s+(?:ate|para|pra|ao|a)\s+(?:o |a |os |as )?(.+)$""")?.let {
            val r = startRoute(tail(it.groupValues[1]))
            return done("Indo para ${r.dest}. São ${km(r.km)} km, cerca de ${r.minutes} minutos.")
        }
        find("""\b(?:ligar|liga|ligue|chamar|telefonar)\s+(?:para|pra)?\s*(?:o |a )?(.+)$""")?.let {
            val name = tail(it.groupValues[1])
            startCall(name)
            return done("Ligando para $name.")
        }
        if (has("""\bpaus(ar|a|e)\b""")) {
            playing = false; return done("Música pausada.")
        }
        if (has("""\b(continu(ar|a|e)|retom(ar|a|e))\b""")) {
            playing = true; if (inMap) showMusic = true; return done("Voltando a tocar.")
        }
        if (has("""\b(proxima|pular|passa)\b""")) {
            skip(1); if (inMap) showMusic = true; return done("Agora: ${track.title}.")
        }
        if (has("""\banterior\b""")) {
            skip(-1); if (inMap) showMusic = true; return done("Agora: ${track.title}.")
        }
        val play = find("""\b(?:tocar|toca|toque|coloca|bota)\s+(.+)$""")
        if (play != null && !Regex("""^(uma |a |alguma )?(musica|som)$""").matches(play.groupValues[1])) {
            val what = tail(play.groupValues[1])
            track = Track(what, "Busca no Spotify", 240)
            trackPos = 0
            playing = true
            if (inMap) showMusic = true
            return done("Tocando $what no Spotify.")
        }
        if (has("""\b(musica|spotify|som|tocar|toca)\b""")) {
            playing = true; if (inMap) showMusic = true; return done("Tocando sua música.")
        }
        if (has("""\b(clima|tempo|temperatura|previsao|chover|chuva)\b""")) {
            if (inMap) showWeather = true else screen = Screen.Home
            return done("Em Jundiaí faz 26 graus e está ensolarado.")
        }
        if (has("""\b(youtube|netflix|video|filme|serie|assistir)\b""")) {
            screen = Screen.Media
            return done(if (moving) "O vídeo fica bloqueado enquanto o carro anda." else "Abrindo o vídeo.")
        }
        if (has("""\bmapa\b""")) {
            screen = Screen.Map; showMusic = false; showWeather = false
            return done("Mostrando só o mapa.")
        }
        if (has("""\b(inicio|tela inicial|voltar)\b""")) {
            screen = Screen.Home; return done("Voltando para o início.")
        }
        if (has("""\b(ajustes|configurac)""")) {
            screen = Screen.Settings; return done("Abrindo os ajustes.")
        }
        find("""\bmodo\s+(dia|noite|claro|escuro)\b""")?.let {
            val day = it.groupValues[1] == "dia" || it.groupValues[1] == "claro"
            night = !day
            return done(if (day) "Modo dia ligado." else "Modo noite ligado.")
        }
        return done("Não entendi. Tente “navegar para casa”, “tocar Djavan” ou “clima”.")
    }
}

fun normalize(s: String): String =
    Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").trim()

fun km(v: Double): String = String.format(java.util.Locale.ROOT, "%.1f", v).replace('.', ',')

fun formatSeconds(secs: Int): String = "%d:%02d".format(secs / 60, secs % 60)
