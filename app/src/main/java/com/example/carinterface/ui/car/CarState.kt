package com.example.carinterface.ui.car

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import com.example.carinterface.data.AgendaEvent
import com.example.carinterface.data.Forecast
import com.example.carinterface.data.NavRoute
import com.example.carinterface.data.Place
import com.example.carinterface.data.SpotifyItem
import com.example.carinterface.data.Quote
import com.example.carinterface.data.Weather
import java.text.Normalizer

const val MAX_SPEED = 140f
const val MOVING_KMH = 5f   // acima disso o vídeo trava

enum class Screen { Home, Map, Music, Media, Settings, Weather }

/** Música que está tocando no celular (Spotify ou outro player), lida da sessão de mídia. */
data class NowPlaying(
    val title: String,
    val artist: String,
    val art: ImageBitmap?,
    val durationMs: Long,
    val app: String?,
)

/** Ligação em andamento ou tocando. */
data class CallInfo(val ringing: Boolean, val name: String?, val since: Long)

/** Estado da tela. Só guarda dados; quem busca e age é o CarController. */
class CarState {
    var screen by mutableStateOf(Screen.Home)
    var night by mutableStateOf(true)
    var userName by mutableStateOf("")

    // GPS
    var speed by mutableFloatStateOf(0f)
    var lat by mutableStateOf<Double?>(null)
    var lon by mutableStateOf<Double?>(null)
    var bearing by mutableFloatStateOf(0f)
    var gpsAllowed by mutableStateOf(false)

    // navegação
    var route by mutableStateOf<NavRoute?>(null)
    var routeStamp by mutableIntStateOf(0)
    var routing by mutableStateOf(false)
    var nextInstruction by mutableStateOf("")
    var nextModifier by mutableStateOf<String?>(null)
    var nextDistanceM by mutableStateOf(0.0)
    var remainingM by mutableStateOf(0.0)
    var remainingS by mutableStateOf(0.0)

    var showMusic by mutableStateOf(false)
    var showWeather by mutableStateOf(false)
    /** o player aparece sozinho no mapa quando há música; o X esconde até a próxima vez */
    var hideMapMusic by mutableStateOf(false)
    var navMuted by mutableStateOf(false)

    // busca de destino
    var searchResults by mutableStateOf<List<Place>>(emptyList())
    var searching by mutableStateOf(false)
    var searchDone by mutableStateOf(false)

    // clima completo
    var forecast by mutableStateOf<Forecast?>(null)
    var forecastLoading by mutableStateOf(false)

    // agenda
    var events by mutableStateOf<List<AgendaEvent>>(emptyList())
    var calendarAllowed by mutableStateOf(false)
    var showAgenda by mutableStateOf(false)

    // biblioteca de músicas
    var spotifyConnected by mutableStateOf(false)
    var spotifyTab by mutableStateOf("Recentes")
    var spotifyItems by mutableStateOf<Map<String, List<SpotifyItem>>>(emptyMap())
    var spotifyLoading by mutableStateOf(false)
    var spotifyError by mutableStateOf<String?>(null)
    /** músicas que tocaram neste celular, para quem não conectou a conta do Spotify */
    var history by mutableStateOf<List<SpotifyItem>>(emptyList())

    // mídia
    var mediaAccess by mutableStateOf(false)
    var nowPlaying by mutableStateOf<NowPlaying?>(null)
    var playing by mutableStateOf(false)
    var positionMs by mutableLongStateOf(0L)

    // dados de fora
    var weather by mutableStateOf<Weather?>(null)
    var ibov by mutableStateOf<Quote?>(null)
    var usd by mutableStateOf<Quote?>(null)
    var marketError by mutableStateOf(false)
    var news by mutableStateOf<List<String>>(emptyList())

    // assistente
    var voiceOpen by mutableStateOf(false)
    var listening by mutableStateOf(false)
    var thinking by mutableStateOf(false)
    var heard by mutableStateOf<String?>(null)
    var reply by mutableStateOf<String?>(null)
    var replyStamp by mutableIntStateOf(0)
    var usingAi by mutableStateOf(false)

    // palavra de chamada "Quinta-feira"
    var wakeEnabled by mutableStateOf(true)
    var wakeStatus by mutableStateOf("")
    var wakeReady by mutableStateOf(false)

    // ligação
    var call by mutableStateOf<CallInfo?>(null)
    var phoneAllowed by mutableStateOf(false)

    /** app de vídeo aberto (youtube, twitch, pluto) */
    var videoApp by mutableStateOf("youtube")
    /** pedido de vídeo por voz: busca (vazio = primeiro vídeo da página) e um carimbo para repetir o mesmo pedido */
    var videoQuery by mutableStateOf<String?>(null)
    var videoStamp by mutableIntStateOf(0)

    /** pontos salvos por voz ("salva esse lugar") */
    var savedPlaces by mutableStateOf<List<com.example.carinterface.data.SavedPlace>>(emptyList())

    /** vídeo ocupando a tela toda (sem velocímetro e menu) */
    var videoFullscreen by mutableStateOf(false)

    var toast by mutableStateOf<String?>(null)
    var toastStamp by mutableIntStateOf(0)

    val moving: Boolean get() = speed > MOVING_KMH
    val musicOnMap: Boolean get() = showMusic || (nowPlaying != null && !hideMapMusic)
    val anyPanel: Boolean get() = musicOnMap || showWeather || call != null
    val hasFix: Boolean get() = lat != null && lon != null

    fun showToast(msg: String) {
        toast = msg
        toastStamp++
    }

    fun openVoice() {
        voiceOpen = true
        heard = null
        reply = null
    }

    fun closeVoice() {
        voiceOpen = false
        listening = false
        thinking = false
        heard = null
        reply = null
    }
}

/** Ações que a interface pode pedir. Implementadas pelo CarController. */
interface CarActions {
    fun command(text: String)
    fun navigate(dest: String)
    fun endRoute()
    fun openInGoogleMaps()
    fun playPause()
    fun next()
    fun previous()
    fun openMusicApp()
    fun requestMediaAccess()
    fun requestPermissions()
    fun openNetflix()
    fun setWake(enabled: Boolean)
    fun seekTo(ms: Long)
    fun searchPlaces(query: String)
    fun navigateTo(place: Place)
    fun toggleNavVoice()
    fun openWeather()
    fun refreshAgenda()
    fun connectSpotify()
    fun disconnectSpotify()
    fun loadSpotify(tab: String, force: Boolean = false)
    fun playItem(item: SpotifyItem)
    fun answerCall()
    fun endCall()
    /** marca o lugar atual (pergunta o nome por voz) */
    fun markPlace()
}

val LocalActions = staticCompositionLocalOf<CarActions> { error("CarActions não fornecido") }

fun normalize(s: String): String =
    Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").trim()

fun km(meters: Double): String =
    if (meters < 1000) "${(meters / 10).toInt() * 10} m"
    else String.format(java.util.Locale.ROOT, "%.1f km", meters / 1000).replace('.', ',')

fun minutes(seconds: Double): String {
    val m = Math.round(seconds / 60).toInt().coerceAtLeast(1)
    return if (m < 60) "$m min" else "${m / 60} h ${m % 60} min"
}

fun formatMs(ms: Long): String {
    val s = (ms / 1000).toInt()
    return "%d:%02d".format(s / 60, s % 60)
}
