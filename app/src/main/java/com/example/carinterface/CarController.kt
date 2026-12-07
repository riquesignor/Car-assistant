package com.example.carinterface

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.TelecomManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import com.example.carinterface.ui.car.CallInfo
import android.os.Looper
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.carinterface.assistant.CarContext
import com.example.carinterface.assistant.CarTools
import com.example.carinterface.assistant.GeminiProvider
import com.example.carinterface.assistant.Role
import com.example.carinterface.assistant.ToolCall
import com.example.carinterface.assistant.Turn
import com.example.carinterface.data.NavRoute
import com.example.carinterface.data.Place
import com.example.carinterface.data.PlayResult
import com.example.carinterface.data.SpotifyClient
import com.example.carinterface.data.SpotifyItem
import com.example.carinterface.data.fetchForecast
import com.example.carinterface.data.NewsItem
import com.example.carinterface.data.PlaceBook
import com.example.carinterface.data.fetchNewsItems
import com.example.carinterface.data.reversePlace
import com.example.carinterface.data.readAgenda
import com.example.carinterface.data.searchPlaces as searchPlacesApi
import org.json.JSONArray
import org.json.JSONObject
import com.example.carinterface.data.SettingsStore
import com.example.carinterface.data.distanceM
import com.example.carinterface.data.fetchNews
import com.example.carinterface.data.fetchQuote
import com.example.carinterface.data.fetchRoute
import com.example.carinterface.data.fetchWeather
import com.example.carinterface.data.geocode
import com.example.carinterface.data.instruction
import com.example.carinterface.device.MediaListener
import com.example.carinterface.ui.car.CarActions
import com.example.carinterface.ui.car.CarState
import com.example.carinterface.ui.car.NowPlaying
import com.example.carinterface.ui.car.Screen
import com.example.carinterface.ui.car.km
import com.example.carinterface.ui.car.minutes
import com.example.carinterface.ui.car.normalize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Liga a tela ao mundo real: GPS, música do celular, agenda, clima, cotações,
 * notícias, rotas e o assistente (Gemini, com regras simples de reserva).
 */
class CarController(
    private val activity: Activity,
    private val state: CarState,
    private val store: SettingsStore,
    private val scope: CoroutineScope,
    private val askPermissions: () -> Unit,
) : CarActions {

    private val ctx: Context get() = activity
    private val ptBR = Locale.forLanguageTag("pt-BR")

    /* =========================== ciclo de vida =========================== */

    private val jobs = mutableListOf<Job>()

    fun start() {
        startLocation()
        startMedia()
        jobs += scope.launch { loop(60_000) { refreshMarket() } }
        jobs += scope.launch { loop(15 * 60_000) { refreshNews() } }
        jobs += scope.launch { loop(1_000) { tickMedia() } }
        jobs += scope.launch { loop(5 * 60_000) { maybeRefreshWeather(force = false) } }
        jobs += scope.launch { loop(10 * 60_000) { refreshAgenda() } }
        state.navMuted = store.getBoolean("navMute", false)
        state.spotifyConnected = spotify.connected
        state.savedPlaces = places.saved
        loadHistory()
    }

    fun stop() {
        jobs.forEach { it.cancel() }; jobs.clear()
        stopLocation()
        stopMedia()
    }

    /** Chamado quando o usuário volta ao app (pode ter dado permissões nos Ajustes do Android). */
    fun onResume() {
        if (!state.gpsAllowed && hasPerm(Manifest.permission.ACCESS_FINE_LOCATION)) startLocation()
        if (!state.mediaAccess) startMedia()
        refreshAgenda()
        startCallWatch()
    }

    /* ============================== ligações ============================== */

    private val telephony by lazy { ctx.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager }
    private val telecom by lazy { ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager }
    private var callWatching = false
    /** nome de quem estamos chamando ou de quem está ligando (vem da notificação do discador) */
    private var callerName: String? = null

    private fun startCallWatch() {
        state.phoneAllowed = hasPerm(Manifest.permission.READ_PHONE_STATE)
        MediaListener.onCaller = { name -> ContextCompat.getMainExecutor(ctx).execute { callerName = name; state.call?.let { state.call = it.copy(name = name) } } }
        if (callWatching || !state.phoneAllowed) return
        callWatching = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            telephony.registerTelephonyCallback(ctx.mainExecutor, object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(s: Int) = onCallState(s)
            })
        } else {
            @Suppress("DEPRECATION")
            telephony.listen(object : PhoneStateListener() {
                @Deprecated("Deprecated in Java")
                override fun onCallStateChanged(s: Int, phoneNumber: String?) = onCallState(s)
            }, PhoneStateListener.LISTEN_CALL_STATE)
        }
    }

    private fun onCallState(s: Int) {
        val now = System.currentTimeMillis()
        when (s) {
            TelephonyManager.CALL_STATE_RINGING -> state.call = CallInfo(true, callerName, now)
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                val c = state.call
                state.call = CallInfo(false, c?.name ?: callerName, if (c == null || c.ringing) now else c.since)
                bringBack(1_200) // a tela do discador vira notificação; o painel continua na frente
            }
            else -> { state.call = null; callerName = null }
        }
    }

    @SuppressLint("MissingPermission")
    override fun answerCall() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasPerm(Manifest.permission.ANSWER_PHONE_CALLS)) {
            runCatching { telecom.acceptRingingCall() }.onFailure { state.showToast("Não deu para atender por aqui") }
        } else askPermissions()
    }

    @SuppressLint("MissingPermission")
    override fun endCall() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && hasPerm(Manifest.permission.ANSWER_PHONE_CALLS)) {
            runCatching { telecom.endCall() }.onFailure { state.showToast("Não deu para desligar por aqui") }
        } else {
            state.showToast("Desligue pelo telefone")
            askPermissions()
        }
    }

    private suspend fun loop(everyMs: Long, block: suspend () -> Unit) {
        while (scope.isActive) {
            runCatching { block() }
            delay(everyMs)
        }
    }

    private fun hasPerm(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    /* =============================== GPS ================================ */

    private val lm by lazy { ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    private var lastFix: Location? = null
    private var lastFixAt = 0L
    private var weatherAt: Location? = null
    private var weatherTime = 0L

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(loc: Location) = onLocation(loc)
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    @SuppressLint("MissingPermission")
    private fun startLocation() {
        val fine = hasPerm(Manifest.permission.ACCESS_FINE_LOCATION)
        state.gpsAllowed = fine
        if (!fine) return
        runCatching { lm.removeUpdates(locationListener) }
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { p ->
            if (runCatching { lm.isProviderEnabled(p) }.getOrDefault(false)) {
                lm.requestLocationUpdates(p, 1000L, 0f, locationListener, Looper.getMainLooper())
                lm.getLastKnownLocation(p)?.let { if (state.lat == null) onLocation(it) }
            }
        }
        // se o GPS ficar mudo por muito tempo, a velocidade volta a zero
        jobs += scope.launch {
            while (isActive) {
                delay(2_000)
                if (state.speed > 0 && SystemClock.elapsedRealtime() - lastFixAt > 10_000) state.speed = 0f
            }
        }
    }

    private fun stopLocation() { runCatching { lm.removeUpdates(locationListener) } }

    private fun onLocation(loc: Location) {
        val prev = lastFix
        val now = SystemClock.elapsedRealtime()
        // o provedor de rede não informa velocidade; aí calculamos entre duas leituras do GPS
        // velocidade calculada pela distância entre duas leituras do GPS
        val computed: Float? = if (prev != null && loc.provider == LocationManager.GPS_PROVIDER && prev.provider == LocationManager.GPS_PROVIDER) {
            val dt = (loc.elapsedRealtimeNanos - prev.elapsedRealtimeNanos) / 1e9f
            val dist = prev.distanceTo(loc)
            // ignora o "tremido" do GPS parado: só conta se andou mais que a margem de erro
            val noise = maxOf(loc.accuracy, prev.accuracy, 3f)
            if (dt in 0.5f..10f) (if (dist > noise) dist / dt * 3.6f else 0f) else null
        } else null
        val kmh = when {
            loc.hasSpeed() && loc.speed > 0.3f -> loc.speed * 3.6f
            computed != null -> computed
            loc.hasSpeed() -> loc.speed * 3.6f
            else -> state.speed
        }
        // leituras de rede são imprecisas: só usamos se ainda não há GPS recente
        if (loc.provider != LocationManager.GPS_PROVIDER && prev?.provider == LocationManager.GPS_PROVIDER && now - lastFixAt < 15_000) return

        state.speed = kmh.coerceIn(0f, 250f)
        state.lat = loc.latitude
        state.lon = loc.longitude
        if (loc.hasBearing() && kmh > 8) state.bearing = loc.bearing
        else state.route?.let { r -> routeBearing(r, loc)?.let { state.bearing = it } }
        lastFix = loc
        lastFixAt = now

        if (weatherAt == null || weatherAt!!.distanceTo(loc) > 3_000) scope.launch { maybeRefreshWeather(force = true) }
        updateNavigation(loc)
        trackStop(loc, state.speed)
    }

    /** Direção da rota a partir de onde o carro está (para a câmera olhar para frente mesmo parado). */
    private fun routeBearing(r: NavRoute, loc: Location): Float? {
        if (r.points.size < 2) return null
        var best = 0
        var bestD = Double.MAX_VALUE
        r.points.forEachIndexed { i, (la, lo) ->
            val d = distanceM(loc.latitude, loc.longitude, la, lo)
            if (d < bestD) { bestD = d; best = i }
        }
        val ahead = r.points.drop(best).firstOrNull { (la, lo) -> distanceM(loc.latitude, loc.longitude, la, lo) > 25 } ?: return null
        val target = Location("").apply { latitude = ahead.first; longitude = ahead.second }
        return (loc.bearingTo(target) + 360f) % 360f
    }

    /* ============================ dados de fora ============================ */

    private suspend fun maybeRefreshWeather(force: Boolean) {
        val fix = lastFix ?: return
        if (!force && System.currentTimeMillis() - weatherTime < 15 * 60_000) return
        weatherAt = fix
        weatherTime = System.currentTimeMillis()
        runCatching { withContext(Dispatchers.IO) { fetchWeather(fix.latitude, fix.longitude) } }
            .onSuccess { state.weather = it }
            .onFailure { weatherAt = null }
    }

    override fun openWeather() {
        state.screen = Screen.Weather
        loadForecast()
    }

    private var forecastAt = 0L

    private fun loadForecast(force: Boolean = false) {
        val lat = state.lat ?: run { state.showToast("Esperando o GPS para a previsão"); return }
        val lon = state.lon ?: return
        if (!force && state.forecast != null && System.currentTimeMillis() - forecastAt < 10 * 60_000) return
        state.forecastLoading = true
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { fetchForecast(lat, lon, state.weather?.city) } }
                .onSuccess { state.forecast = it; forecastAt = System.currentTimeMillis() }
                .onFailure { if (state.forecast == null) state.showToast("Não deu para carregar a previsão") }
            state.forecastLoading = false
        }
    }

    override fun refreshAgenda() {
        val allowed = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        state.calendarAllowed = allowed
        if (!allowed) return
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { readAgenda(ctx) } }.onSuccess { state.events = it }
        }
    }

    private suspend fun refreshMarket() {
        val ibov = runCatching { withContext(Dispatchers.IO) { fetchQuote("^BVSP") } }.getOrNull()
        val usd = runCatching { withContext(Dispatchers.IO) { fetchQuote("BRL=X") } }.getOrNull()
        if (ibov != null) state.ibov = ibov
        if (usd != null) state.usd = usd
        state.marketError = ibov == null && usd == null
    }

    private var newsItems: List<NewsItem> = emptyList()

    private suspend fun refreshNews() {
        runCatching { withContext(Dispatchers.IO) { fetchNewsItems() } }.onSuccess {
            if (it.isNotEmpty()) { newsItems = it; state.news = it.map { n -> n.title } }
        }
    }

    /** Manchetes para a assistente: título e um resumo curto. */
    private fun newsText(limit: Int = 6): String =
        newsItems.take(limit).joinToString("\n") { "- ${it.title}${if (it.summary.isNotBlank()) ": ${it.summary}" else ""}" }

    /* ============================ lugares ============================ */

    private val places by lazy { PlaceBook(store) }
    /** esperando o nome do lugar que o motorista pediu para salvar */
    private var pendingSpot: Pair<Double, Double>? = null
    private var listenAfterSpeech = false
    private var stopSince = 0L
    private var stopAt: Location? = null
    private var stopLogged = false

    /** A MainActivity pergunta isso quando termina de falar: se sim, já abre o microfone. */
    fun consumeListenRequest(): Boolean = listenAfterSpeech.also { listenAfterSpeech = false }

    override fun markPlace() {
        val msg = savePlaceHere(null)
        state.openVoice()
        state.reply = msg
        state.replyStamp++
        onSpeak(msg)
    }

    private fun savePlaceHere(name: String?): String {
        val lat = state.lat ?: return "Ainda estou esperando o sinal do GPS."
        val lon = state.lon ?: return "Ainda estou esperando o sinal do GPS."
        val clean = name?.trim()?.trimEnd('.', '!')?.replaceFirstChar { it.uppercase() }
        if (clean.isNullOrBlank()) {
            pendingSpot = lat to lon
            listenAfterSpeech = true
            return "Qual o nome desse lugar?"
        }
        places.save(clean, lat, lon)
        state.savedPlaces = places.saved
        return "Salvei $clean. Quando quiser voltar, é só dizer: me leva para $clean."
    }

    /** Parado por 4 minutos no mesmo lugar: guarda como lugar visitado. */
    private fun trackStop(loc: Location, kmh: Float) {
        val now = System.currentTimeMillis()
        val at = stopAt
        if (kmh > 6 || at == null || at.distanceTo(loc) > 120) {
            stopAt = loc; stopSince = now; stopLogged = false
            return
        }
        if (!stopLogged && now - stopSince > 4 * 60_000) {
            stopLogged = true
            scope.launch {
                val name = runCatching { withContext(Dispatchers.IO) { reversePlace(loc.latitude, loc.longitude) } }.getOrNull()
                    ?: return@launch
                places.visit(name, loc.latitude, loc.longitude)
            }
        }
    }

    /* =============================== música ============================== */

    private val msm by lazy { ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager }
    private val listenerComponent by lazy { ComponentName(ctx, MediaListener::class.java) }
    private var media: MediaController? = null
    private var sessionsListenerOn = false

    private val mediaCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = readMedia()
        override fun onPlaybackStateChanged(st: PlaybackState?) = readMedia()
        override fun onSessionDestroyed() { attach(null); pickSession() }
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { pickSession() }

    private fun mediaAllowed() = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    private fun startMedia() {
        state.mediaAccess = mediaAllowed()
        if (!state.mediaAccess) return
        try {
            if (!sessionsListenerOn) {
                msm.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent)
                sessionsListenerOn = true
            }
            pickSession()
        } catch (_: SecurityException) {
            state.mediaAccess = false
        }
    }

    private fun stopMedia() {
        if (sessionsListenerOn) runCatching { msm.removeOnActiveSessionsChangedListener(sessionsListener) }
        sessionsListenerOn = false
        attach(null)
    }

    private fun pickSession() {
        val list = try { msm.getActiveSessions(listenerComponent) } catch (_: SecurityException) { emptyList() }
        // prefere quem está tocando agora; depois o mais recente
        val best = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull()
        attach(best)
    }

    private fun attach(c: MediaController?) {
        if (media?.sessionToken == c?.sessionToken && c != null) return
        media?.unregisterCallback(mediaCallback)
        media = c
        c?.registerCallback(mediaCallback, android.os.Handler(Looper.getMainLooper()))
        readMedia()
    }

    private fun readMedia() {
        val c = media
        val md = c?.metadata
        if (c == null || md == null) {
            state.nowPlaying = null; state.playing = false; state.positionMs = 0
            return
        }
        val title = md.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
        val artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
        val art: Bitmap? = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val appName = runCatching {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(c.packageName, 0)).toString()
        }.getOrNull()
        val old = state.nowPlaying
        if (old?.title != title && title.isNotBlank()) {
            addHistory(SpotifyItem("search:$title $artist", title, artist, null))
            if (old == null) state.hideMapMusic = false
        }
        state.nowPlaying = NowPlaying(
            title = title.ifBlank { "Sem título" },
            artist = artist,
            art = if (old != null && old.title == title && art == null) old.art else art?.asImageBitmap(),
            durationMs = md.getLong(MediaMetadata.METADATA_KEY_DURATION),
            app = appName,
        )
        tickMedia()
    }

    private fun tickMedia() {
        val ps = media?.playbackState ?: return
        state.playing = ps.state == PlaybackState.STATE_PLAYING
        var pos = ps.position
        if (state.playing && ps.lastPositionUpdateTime > 0) {
            pos += ((SystemClock.elapsedRealtime() - ps.lastPositionUpdateTime) * ps.playbackSpeed).toLong()
        }
        val dur = state.nowPlaying?.durationMs ?: 0
        state.positionMs = if (dur > 0) pos.coerceIn(0, dur) else pos.coerceAtLeast(0)
    }

    override fun playPause() {
        val c = media ?: return openMusicApp()
        if (state.playing) c.transportControls.pause() else c.transportControls.play()
    }

    override fun next() { media?.transportControls?.skipToNext() ?: openMusicApp() }
    override fun previous() { media?.transportControls?.skipToPrevious() ?: openMusicApp() }

    override fun openMusicApp() {
        val launch = ctx.packageManager.getLaunchIntentForPackage(SPOTIFY)
        if (launch != null) ctx.startActivity(launch) else state.showToast("Instale o Spotify para tocar música")
    }

    override fun requestMediaAccess() {
        try {
            ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            state.showToast("Ative o Car interface na lista")
        } catch (_: ActivityNotFoundException) {
            state.showToast("Este aparelho não abre essa configuração")
        }
    }

    override fun requestPermissions() = askPermissions()

    private fun spotifySession(): MediaController? = try {
        msm.getActiveSessions(listenerComponent).firstOrNull { it.packageName == SPOTIFY }
    } catch (_: SecurityException) { null }

    /**
     * Toca uma música sem tirar o motorista do painel. Tenta, nesta ordem:
     * 1) a sessão de mídia do Spotify já aberta (manda tocar em segundo plano);
     * 2) a API do Spotify (conta conectada + Premium);
     * 3) abrir o Spotify com a busca e trazer o painel de volta logo depois.
     */
    private suspend fun playMusic(query: String, uri: String? = null): String {
        musicStartedAt = System.currentTimeMillis()
        titleBeforeRequest = currentTitle()
        state.showToast("Pedindo para tocar $query…")
        val ok = "~Tocando $query."
        // com a conta conectada, acha a faixa exata; tocar por uri é bem mais certeiro que por busca
        val target = uri ?: if (spotify.connected) withContext(Dispatchers.IO) { spotify.searchTrack(query) } else null

        // 1) Spotify já aberto: manda tocar sem sair do painel e confere se trocou de música mesmo
        spotifySession()?.let { sp ->
            val actions = sp.playbackState?.actions ?: 0L
            if (target != null && actions and PlaybackState.ACTION_PLAY_FROM_URI != 0L) sp.transportControls.playFromUri(Uri.parse(target), Bundle())
            else sp.transportControls.playFromSearch(query, Bundle())
            if (waitNewTrack(6_000)) return ok
        }

        // 2) Conta conectada: manda pela internet (precisa de Premium)
        if (target != null && spotify.connected) {
            if (withContext(Dispatchers.IO) { spotify.play(target) } == PlayResult.Ok && waitNewTrack(5_000)) return ok
        }

        // 3) Abre o Spotify já com a música e traz o painel de volta
        val intent = if (target != null) Intent(Intent.ACTION_VIEW, Uri.parse(target)).setPackage(SPOTIFY)
        else Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(SearchManager.QUERY, query)
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            setPackage(SPOTIFY)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(intent)
            bringBack()
        } catch (_: ActivityNotFoundException) {
            // sem Spotify: tenta o player que estiver aberto (YouTube Music, Deezer…)
            media?.transportControls?.playFromSearch(query, Bundle()) ?: return "O Spotify não está instalado."
            return if (waitNewTrack(6_000)) ok else "O player não começou a tocar $query."
        }
        return if (waitNewTrack(9_000)) ok
        else "Pedi ao Spotify para tocar $query, mas ele não trocou de música. Abra o Spotify e veja se ele toca por lá."
    }

    private fun currentTitle(): String? = (spotifySession() ?: media)?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)

    /**
     * Espera a música pedida começar: precisa trocar de faixa, não basta voltar a tocar a antiga.
     * Se a nova faixa carregou mas ficou pausada, dá o play nela.
     */
    private suspend fun waitNewTrack(timeoutMs: Long): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        var nudged = false
        while (System.currentTimeMillis() < end) {
            val sp = spotifySession() ?: media
            val title = sp?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            val changed = title != null && title != titleBeforeRequest
            if (changed) {
                if (sp?.playbackState?.state == PlaybackState.STATE_PLAYING) return true
                if (!nudged) { sp?.transportControls?.play(); nudged = true }
            }
            delay(300)
        }
        return false
    }

    /** Volta para o painel depois que o Spotify abriu para começar a tocar. */
    private fun bringBack(delayMs: Long = 2_500) {
        scope.launch {
            delay(delayMs)
            runCatching {
                ctx.startActivity(
                    Intent(ctx, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    /** Retoma a música (por exemplo, se o reconhecimento de voz a pausou). */
    fun resumeMusic() {
        scope.launch {
            delay(600)
            // pediu outra música: não volta a tocar a antiga por cima
            if (System.currentTimeMillis() - musicStartedAt < 20_000) return@launch
            val sp = media ?: spotifySession() ?: return@launch
            if (sp.playbackState?.state != PlaybackState.STATE_PLAYING) sp.transportControls.play()
        }
    }

    /** quando pedimos para tocar algo; a fala de confirmação não pode pausar a música que está começando */
    private var musicStartedAt = 0L
    /** a música que tocava antes do pedido, para não confundir com a nova */
    private var titleBeforeRequest: String? = null

    /**
     * Chamado quando a fala termina. Se uma música foi pedida há pouco e o player ficou parado
     * (ele perdeu o áudio enquanto carregava), manda tocar de novo.
     */
    fun onSpeechDone() {
        if (System.currentTimeMillis() - musicStartedAt > 20_000) return
        scope.launch {
            delay(700)
            val sp = spotifySession() ?: media ?: return@launch
            // só retoma se já for a música nova; a antiga fica parada
            val title = sp.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            if (title != null && title != titleBeforeRequest && sp.playbackState?.state != PlaybackState.STATE_PLAYING) sp.transportControls.play()
        }
    }

    override fun seekTo(ms: Long) {
        media?.transportControls?.seekTo(ms)
        state.positionMs = ms
    }

    /* ---------------- biblioteca de músicas ---------------- */

    private val spotify by lazy { SpotifyClient(store) }

    private fun loadHistory() {
        val raw = store.getString("history")
        if (raw.isBlank()) return
        state.history = runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                SpotifyItem(o.getString("u"), o.getString("t"), o.optString("s"), null)
            }
        }.getOrDefault(emptyList())
    }

    private fun addHistory(item: SpotifyItem) {
        val list = (listOf(item) + state.history.filter { it.title != item.title }).take(40)
        state.history = list
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("u", it.uri).put("t", it.title).put("s", it.subtitle)) }
        store.putString("history", a.toString())
    }

    override fun connectSpotify() {
        if (spotify.clientId.isBlank()) {
            state.showToast("Coloque o Spotify Client ID nos Ajustes")
            state.screen = Screen.Settings
            return
        }
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(spotify.authorizeUrl())))
        } catch (_: ActivityNotFoundException) {
            state.showToast("Nenhum navegador para fazer o login")
        }
    }

    /** Chamado quando o login do Spotify volta para o app (carinterface://callback). */
    fun onSpotifyCallback(uri: Uri) {
        val code = uri.getQueryParameter("code")
        if (code == null) { state.showToast("Login do Spotify cancelado"); return }
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { spotify.finishLogin(code) } }
                .onSuccess {
                    state.spotifyConnected = true
                    state.spotifyItems = emptyMap()
                    state.screen = Screen.Music
                    state.showToast("Spotify conectado")
                    loadSpotify(state.spotifyTab, force = true)
                }
                .onFailure { state.showToast("Não deu para conectar o Spotify") }
        }
    }

    override fun disconnectSpotify() {
        spotify.logout()
        state.spotifyConnected = false
        state.spotifyItems = emptyMap()
    }

    override fun loadSpotify(tab: String, force: Boolean) {
        state.spotifyTab = tab
        state.spotifyError = null
        if (!state.spotifyConnected || tab == "Neste celular") return
        if (!force && state.spotifyItems.containsKey(tab)) return
        state.spotifyLoading = true
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    when (tab) {
                        "Mais ouvidas" -> spotify.topTracks()
                        "Curtidas" -> spotify.liked()
                        "Playlists" -> spotify.playlists()
                        else -> spotify.recentlyPlayed()
                    }
                }
            }.onSuccess { state.spotifyItems = state.spotifyItems + (tab to it) }
                .onFailure { state.spotifyError = "Não deu para carregar do Spotify. Verifique a internet ou conecte de novo." }
            state.spotifyLoading = false
        }
    }

    override fun playItem(item: SpotifyItem) {
        scope.launch {
            val q = listOf(item.title, item.subtitle).filter { it.isNotBlank() }.joinToString(" ")
            val uri = item.uri.takeIf { it.startsWith("spotify:") }
            state.showToast(playMusic(if (item.isPlaylist) item.title else q, uri))
        }
    }

    private fun mediaAction(action: String): String {
        val c = media ?: return if (state.mediaAccess) "Nada está tocando agora." else
            "Preciso do acesso às notificações para controlar a música. Ative em Ajustes."
        val tc = c.transportControls
        return when (normalize(action)) {
            "pausar", "pause", "parar" -> { tc.pause(); "~Música pausada." }
            "tocar", "play", "retomar", "continuar" -> { tc.play(); "~Voltando a tocar." }
            "proxima", "next", "pular" -> { tc.skipToNext(); "~Próxima música." }
            "anterior", "previous", "voltar" -> { tc.skipToPrevious(); "~Música anterior." }
            else -> "Não sei fazer \"$action\" com a música."
        }
    }

    /* ============================== ligações ============================= */

    private fun call(name: String): String {
        if (!hasPerm(Manifest.permission.READ_CONTACTS)) {
            askPermissions()
            return "Preciso de permissão para ver seus contatos."
        }
        val target = normalize(name)
        var best: Pair<String, String>? = null
        var bestScore = -1
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null,
        )?.use { cur ->
            while (cur.moveToNext()) {
                val display = cur.getString(0) ?: continue
                val number = cur.getString(1) ?: continue
                val n = normalize(display)
                val score = when {
                    n == target -> 3
                    n.startsWith(target) -> 2
                    n.split(" ").any { it == target } -> 2
                    n.contains(target) -> 1
                    else -> 0
                }
                if (score > bestScore && score > 0) { best = display to number; bestScore = score }
            }
        }
        val (display, number) = best ?: return "Não achei $name nos seus contatos."
        val uri = Uri.parse("tel:" + Uri.encode(number))
        callerName = display
        return if (hasPerm(Manifest.permission.CALL_PHONE)) {
            ctx.startActivity(Intent(Intent.ACTION_CALL, uri))
            "Ligando para $display."
        } else {
            ctx.startActivity(Intent(Intent.ACTION_DIAL, uri))
            "Abri o discador com o número de $display."
        }
    }

    /* ============================= navegação ============================= */

    private var stepIndex = 0
    private var offRouteCount = 0
    private var lastReroute = 0L

    override fun navigate(dest: String) { scope.launch { speakReply(startRoute(dest)) } }

    private fun speakReply(text: String) = onSpeak(text)

    /** Calcula a rota e devolve a frase para falar. */
    private suspend fun startRoute(dest: String): String {
        val lat = state.lat; val lon = state.lon
        if (lat == null || lon == null) {
            return if (!state.gpsAllowed) { askPermissions(); "Preciso da sua localização para traçar a rota." }
            else "Ainda estou esperando o sinal do GPS."
        }
        val key = normalize(dest)
        if (key !in setOf("casa", "minha casa", "trabalho", "o trabalho", "meu trabalho")) {
            places.find(dest)?.let { known ->
                state.routing = true
                return try { routeTo(known) } catch (_: Exception) { "Não consegui calcular a rota agora. Verifique a internet." } finally { state.routing = false }
            }
        }
        val saved = when (key) {
            "casa", "minha casa" -> store.getString("casa").ifBlank { return "Cadastre o endereço de casa nos Ajustes." }
            "trabalho", "o trabalho", "meu trabalho" -> store.getString("trabalho").ifBlank { return "Cadastre o endereço do trabalho nos Ajustes." }
            else -> null
        }
        state.routing = true
        try {
            val place = withContext(Dispatchers.IO) { geocode(saved ?: dest, lat, lon) }
                ?: return "Não encontrei \"$dest\"."
            val named = if (saved != null) place.copy(name = dest.replaceFirstChar { it.uppercase() }) else place
            return routeTo(named)
        } catch (e: Exception) {
            return "Não consegui calcular a rota agora. Verifique a internet."
        } finally {
            state.routing = false
        }
    }

    private suspend fun routeTo(place: Place): String {
        val lat = state.lat ?: return "Ainda estou esperando o sinal do GPS."
        val lon = state.lon ?: return "Ainda estou esperando o sinal do GPS."
        val route = withContext(Dispatchers.IO) { fetchRoute(lat, lon, place) }
        setRoute(route)
        state.screen = Screen.Map
        state.searchResults = emptyList()
        state.searchDone = false
        return "Indo para ${route.dest}. ${km(route.distanceM)}, cerca de ${minutes(route.durationS)}."
    }

    override fun navigateTo(place: Place) {
        scope.launch {
            state.routing = true
            val msg = runCatching { routeTo(place) }.getOrElse { "Não consegui calcular a rota agora. Verifique a internet." }
            state.routing = false
            onSpeak(msg)
        }
    }

    private var searchJob: Job? = null

    override fun searchPlaces(query: String) {
        searchJob?.cancel()
        val q = query.trim()
        if (q.length < 3) { state.searchResults = emptyList(); state.searchDone = false; return }
        searchJob = scope.launch {
            delay(450) // espera parar de digitar
            state.searching = true
            val res = runCatching { withContext(Dispatchers.IO) { searchPlacesApi(q, state.lat, state.lon) } }.getOrDefault(emptyList())
            state.searchResults = res
            state.searching = false
            state.searchDone = true
        }
    }

    override fun toggleNavVoice() {
        state.navMuted = !state.navMuted
        store.putBoolean("navMute", state.navMuted)
        state.showToast(if (state.navMuted) "Voz do mapa desligada" else "Voz do mapa ligada")
    }

    /** avisos já falados, para não repetir: "passo:faixa" */
    private val announced = mutableSetOf<String>()

    private fun navSay(text: String) { if (!state.navMuted) onSpeak(text) }

    private fun setRoute(route: NavRoute) {
        state.route = route
        state.routeStamp++
        stepIndex = 0
        offRouteCount = 0
        announced.clear()
        state.remainingM = route.distanceM
        state.remainingS = route.durationS
        lastFix?.let { updateNavigation(it) } ?: run {
            route.steps.getOrNull(1)?.let { s ->
                state.nextInstruction = instruction(s); state.nextModifier = s.modifier; state.nextDistanceM = route.steps[0].distanceM
            }
        }
    }

    override fun endRoute() {
        state.route = null
        state.nextInstruction = ""
    }

    private fun updateNavigation(loc: Location) {
        val route = state.route ?: return
        val steps = route.steps
        if (steps.isEmpty()) return

        // avança a manobra quando passamos perto dela
        while (stepIndex + 1 < steps.size) {
            val nx = steps[stepIndex + 1]
            if (distanceM(loc.latitude, loc.longitude, nx.lat, nx.lon) < 25) stepIndex++ else break
        }
        val next = steps.getOrNull(stepIndex + 1) ?: steps.last()
        val toNext = distanceM(loc.latitude, loc.longitude, next.lat, next.lon)
        state.nextInstruction = instruction(next)
        state.nextModifier = if (next.type == "arrive") null else next.modifier
        state.nextDistanceM = toNext
        val after = steps.drop(stepIndex + 2).sumOf { it.distanceM }
        state.remainingM = toNext + after
        state.remainingS = route.durationS * (state.remainingM / route.distanceM.coerceAtLeast(1.0))

        // aviso antecipado (mais cedo em velocidade alta) e aviso na hora da manobra
        val idx = stepIndex + 1
        val early = if (state.speed > 70) 800.0 else 300.0
        if (next.type != "arrive") {
            if (toNext in 120.0..early && announced.add("$idx:early")) {
                navSay("Em ${km(Math.round(toNext / 50.0) * 50.0)}, ${instruction(next).replaceFirstChar { it.lowercase() }}.")
            } else if (toNext < 60 && announced.add("$idx:now")) {
                navSay(instruction(next) + ".")
            }
        }

        if (distanceM(loc.latitude, loc.longitude, route.destLat, route.destLon) < 30) {
            endRoute()
            onSpeak("Você chegou a ${route.dest}.")
            return
        }

        // saiu da rota? recalcula (no máximo a cada 20 s)
        val nearest = route.points.minOf { (la, lo) -> distanceM(loc.latitude, loc.longitude, la, lo) }
        offRouteCount = if (nearest > 70) offRouteCount + 1 else 0
        val now = SystemClock.elapsedRealtime()
        if (offRouteCount >= 3 && now - lastReroute > 20_000) {
            lastReroute = now
            offRouteCount = 0
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        fetchRoute(loc.latitude, loc.longitude, com.example.carinterface.data.Place(route.dest, route.destLat, route.destLon))
                    }
                }.onSuccess { setRoute(it); state.showToast("Rota recalculada") }
            }
        }
    }

    override fun openInGoogleMaps() {
        val r = state.route ?: return
        val nav = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${r.destLat},${r.destLon}"))
            .setPackage("com.google.android.apps.maps")
        try {
            ctx.startActivity(nav)
        } catch (_: ActivityNotFoundException) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${r.destLat},${r.destLon}?q=${r.destLat},${r.destLon}")))
            } catch (_: ActivityNotFoundException) {
                state.showToast("Nenhum app de mapas instalado")
            }
        }
    }

    override fun openNetflix() {
        if (state.moving) { state.showToast("Vídeo só com o carro parado"); return }
        val launch = ctx.packageManager.getLaunchIntentForPackage("com.netflix.mediaclient")
        if (launch != null) ctx.startActivity(launch)
        else ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.netflix.com")))
    }

    /* ============================= assistente ============================= */

    /** Fala a resposta (definido pela MainActivity, que tem o TextToSpeech). */
    var onSpeak: (String) -> Unit = {}

    /** Liga/desliga a palavra de chamada (a MainActivity cuida do microfone). */
    var onWakeToggle: (Boolean) -> Unit = {}

    override fun setWake(enabled: Boolean) {
        state.wakeEnabled = enabled
        store.putBoolean("wake", enabled)
        onWakeToggle(enabled)
    }

    override fun command(text: String) {
        // "Quinta-feira, toca Djavan": tira o nome do começo
        val raw = text.trim().replace(Regex("^(?i)(ok |ei |oi )?quinta[- ]?feira[,.!]?\\s*"), "").trim()
        if (raw.isEmpty()) { state.reply = "Pois não?"; state.replyStamp++; onSpeak("Pois não?"); return }
        state.voiceOpen = true
        state.heard = raw
        state.reply = null
        // resposta à pergunta "Qual o nome desse lugar?"
        pendingSpot?.let { (la, lo) ->
            pendingSpot = null
            val n = normalize(raw)
            val msg = if (n in setOf("cancelar", "cancela", "deixa", "nada", "esquece")) "Tudo bem, não salvei."
            else {
                val name = raw.replace(Regex("^(?i)(o nome (é|e)|chama|pode chamar de|salva como|coloca|é|e)\\s+"), "").trim()
                places.save(name.replaceFirstChar { it.uppercase() }, la, lo)
                state.savedPlaces = places.saved
                "Salvei ${name.replaceFirstChar { it.uppercase() }}. Quando quiser voltar, é só dizer: me leva para $name."
            }
            state.reply = msg; state.replyStamp++; onSpeak(msg)
            return
        }
        state.thinking = true
        val asked = System.currentTimeMillis()
        scope.launch {
            val key = store.getString("gemini")
            val answer = if (key.isNotBlank()) {
                state.usingAi = true
                runCatching { askGemini(key, raw) }.getOrElse { rules(raw) ?: "A IA não respondeu agora. Verifique a internet ou a chave do Gemini." }
            } else {
                state.usingAi = false
                rules(raw) ?: "Não entendi. Para conversar livremente, coloque a chave do Gemini nos Ajustes."
            }
            state.thinking = false
            state.replyStamp++
            // pedido de música: a própria música é a resposta; falar por cima pausaria o Spotify
            // ações (tocar, pausar, abrir tela…) não precisam de resposta falada; só o que informa algo
            val silent = answer.startsWith("~")
            val text = answer.removePrefix("~")
            state.reply = text
            if (!silent && !(musicStartedAt >= asked && text.startsWith("Tocando"))) onSpeak(text)
        }
    }

    private fun panelSituation(): String = buildString {
        state.weather?.let {
            append("Clima agora${it.city?.let { c -> " em $c" } ?: ""}: ${it.tempC} graus, ${it.description.lowercase()}, ")
            append("máxima ${it.maxC}, mínima ${it.minC}. ")
        } ?: append("Clima: sem dados ainda. ")
        state.route?.let {
            append("Rota ativa para ${it.dest}: faltam ${km(state.remainingM)}, ${minutes(state.remainingS)}. ")
            if (state.nextInstruction.isNotBlank()) append("Próxima manobra: ${state.nextInstruction} em ${km(state.nextDistanceM)}. ")
        } ?: append("Nenhuma rota ativa. ")
        state.nowPlaying?.let { append("Tocando: ${it.title} de ${it.artist}${if (state.playing) "" else " (pausado)"}. ") }
            ?: append("Nenhuma música tocando. ")
        state.ibov?.let { append("Ibovespa: %.0f pontos (%+.2f%%). ".format(ptBR, it.price, it.changePct)) }
        state.usd?.let { append("Dólar: R$ %.2f (%+.2f%%). ".format(ptBR, it.price, it.changePct)) }
        if (state.news.isNotEmpty()) append("Manchetes do g1: ${state.news.take(5).joinToString(" | ")}. ")
        if (state.events.isNotEmpty()) {
            val f = SimpleDateFormat("EEE d/MM HH:mm", ptBR)
            val fd = SimpleDateFormat("EEE d/MM", ptBR)
            append("Agenda: " + state.events.take(6).joinToString(" | ") {
                "${it.title} (${if (it.allDay) fd.format(Date(it.beginMs)) + ", dia todo" else f.format(Date(it.beginMs))}${it.location?.let { l -> ", em $l" } ?: ""})"
            } + ". ")
        }
        if (places.saved.isNotEmpty()) append("Lugares salvos pelo motorista (use o nome em navegarPara): ${places.saved.joinToString(", ") { it.name }}. ")
        places.frequent().takeIf { it.isNotEmpty() }?.let { v -> append("Lugares onde o carro costuma parar: ${v.joinToString(", ") { "${it.name} (${it.count}x)" }}. ") }
                if (state.userName.isNotBlank()) append("O motorista se chama ${state.userName}. ")
        append("Tela aberta: ${state.screen.name}.")
    }

    private suspend fun askGemini(key: String, text: String): String {
        val provider = GeminiProvider(key)
        val context = CarContext(
            latitude = state.lat, longitude = state.lon, speedKmh = state.speed.toDouble(),
            localTime = SimpleDateFormat("EEEE, d 'de' MMMM, HH:mm", ptBR).format(Date()),
            extra = panelSituation(),
        )
        val reply = withContext(Dispatchers.IO) { provider.respond(listOf(Turn(Role.USER, text)), CarTools.todas, context) }
        val results = reply.toolCalls.map { execute(it) }
        // a fala do modelo vem primeiro; se ele só chamou ferramentas, usamos o resultado delas
        val failed = results.filter { it.startsWith("!") }
        if (failed.isNotEmpty()) return failed.joinToString(" ") { it.removePrefix("!") }
        // só ações (tocar, pausar, abrir tela…): nada a falar
        if (results.isNotEmpty() && results.all { it.startsWith("~") }) return "~" + results.joinToString(" ") { it.removePrefix("~") }
        return reply.speech?.trim()?.takeIf { it.isNotEmpty() }
            ?: results.joinToString(" ") { it.removePrefix("~") }.ifBlank { "Pronto." }
    }

    /** Executa uma ferramenta. Resultado começando com "!" indica falha, que deve ser falada no lugar do texto do modelo. */
    private suspend fun execute(call: ToolCall): String {
        fun arg(n: String) = (call.args[n] as? String)?.trim().orEmpty()
        return when (call.name) {
            "navegarPara" -> startRoute(arg("destino")).let { if (it.startsWith("Indo")) it else "!$it" }
            "encerrarRota" -> { endRoute(); "~Rota encerrada." }
            "tocarMusica" -> playMusic(arg("consulta"))
            "controlarMusica" -> mediaAction(arg("acao"))
            "ligarPara" -> call(arg("contato")).let { if (it.startsWith("Ligando") || it.startsWith("Abri")) "~$it" else "!$it" }
            "abrirTela" -> openScreen(arg("tela"))
            "tocarVideo" -> playVideo(arg("busca"))
            "lerNoticias" -> {
                if (newsItems.isEmpty()) refreshNews()
                if (newsItems.isEmpty()) "!Não consegui carregar as notícias agora." else newsText(8)
            }
            "salvarLugar" -> savePlaceHere(arg("nome"))
            "mudarTema" -> { val day = normalize(arg("modo")) in setOf("dia", "claro"); state.night = !day; if (day) "~Modo dia." else "~Modo noite." }
            else -> "!Não sei fazer isso ainda."
        }
    }

    private fun leaveFullscreen() { state.videoFullscreen = false }

    /** Abre o YouTube e toca o primeiro vídeo (da busca, se houver). */
    private fun playVideo(query: String): String {
        state.screen = Screen.Media
        state.videoApp = "youtube"
        if (state.moving || !state.gpsAllowed) return "O vídeo fica bloqueado enquanto o carro anda."
        state.videoQuery = query.trim()
        state.videoStamp++
        return if (query.isBlank()) "~Tocando o primeiro vídeo." else "~Procurando $query no YouTube."
    }

    private fun openScreen(name: String): String = when (normalize(name).replace('_', ' ')) {
        "tela cheia", "video tela cheia" -> {
            state.screen = Screen.Media
            if (state.moving) "O vídeo fica bloqueado enquanto o carro anda." else { state.videoFullscreen = true; "~Vídeo em tela cheia." }
        }
        "sair da tela cheia", "sair tela cheia" -> { state.videoFullscreen = false; "~Saindo da tela cheia." }
        "mapa" -> { leaveFullscreen(); state.screen = Screen.Map; "~Abrindo o mapa." }
        "video", "videos", "youtube", "netflix" -> {
            state.screen = Screen.Media
            if (state.moving) "O vídeo fica bloqueado enquanto o carro anda." else "~Abrindo o vídeo."
        }
        "ajustes", "configuracoes" -> { leaveFullscreen(); state.screen = Screen.Settings; "~Abrindo os ajustes." }
        "musica", "musicas", "spotify" -> { leaveFullscreen(); state.screen = Screen.Music; "~Abrindo as músicas." }
        "clima", "previsao", "tempo" -> { leaveFullscreen(); openWeather(); "~Abrindo a previsão do tempo." }
        else -> { leaveFullscreen(); state.screen = Screen.Home; "~Voltando ao início." }
    }

    /** Comandos sem IA (quando não há chave ou internet). Devolve null se não entendeu. */
    private suspend fun rules(input: String): String? {
        val raw = input.trim()
        val t = normalize(raw)
        fun find(p: String) = Regex(p).find(t)
        fun has(p: String) = Regex(p).containsMatchIn(t)
        // devolve o trecho do texto original, com acentos
        fun original(group: String): String =
            if (t.length == raw.length) raw.substring(raw.length - group.length).trim() else group.trim()

        if (has("""\b(encerrar|cancelar|parar)\s+(a\s+)?(rota|navegacao)\b""")) { endRoute(); return "Rota encerrada." }
        find("""\b(?:salva|salvar|marca|marcar|guarda|guardar)\s+(?:esse|este|o|aqui|meu)?\s*(?:lugar|local|ponto|endereco)?(?:\s+como\s+(.+))?$""")?.let {
            if (has("""\b(lugar|local|ponto|aqui|endereco)\b""")) return savePlaceHere(it.groupValues[1].takeIf { g -> g.isNotBlank() }?.let { g -> original(g) })
        }
        find("""\b(?:roda|rodar|toca|tocar|coloca|abre|abrir|bota)\s+(?:o\s+)?(?:primeiro\s+)?video(?:\s+(?:de|do|da|sobre)\s+(.+))?$""")?.let {
            return playVideo(it.groupValues[1].takeIf { g -> g.isNotBlank() }?.let { g -> original(g) } ?: "")
        }
        // navegar entre as telas por voz
        if (has("""\b(sair|fechar|tirar)\s+(da\s+|a\s+)?tela cheia\b""")) return openScreen("sair da tela cheia")
        if (has("""\btela cheia\b""")) return openScreen("tela cheia")
        find("""^(?:abr(?:e|ir|a)|mostr(?:a|ar|e)|vai para|ir para|volta(?:r)? (?:para|pra)|vai pra|ir pra)\s+(?:a |o |as |os )?(?:tela (?:de |do |da )?)?(inicio|inicial|mapa|musica|musicas|spotify|clima|previsao|tempo|video|videos|youtube|netflix|ajustes|configuracoes)$""")?.let {
            return openScreen(if (it.groupValues[1] == "inicial") "inicio" else it.groupValues[1])
        }
        if (has("""^(atender|atende)\b""")) { answerCall(); return "Atendendo." }
        if (has("""^(desligar|desliga|recusar|recusa)( a)?( ligacao| chamada)?$""")) { endCall(); return "Desligando." }
        find("""\b(?:navegar|navegue|me leva|levar|ir|vamos|rota)\s+(?:ate|para|pra|ao|a)\s+(?:o |a |os |as )?(.+)$""")?.let {
            return startRoute(original(it.groupValues[1]))
        }
        find("""\b(?:ligar|liga|ligue|chamar|telefonar)\s+(?:para|pra)?\s*(?:o |a )?(.+)$""")?.let {
            return call(original(it.groupValues[1]))
        }
        if (has("""\bpaus(ar|a|e)\b""")) return mediaAction("pausar")
        if (has("""\b(continu(ar|a|e)|retom(ar|a|e))\b""")) return mediaAction("tocar")
        if (has("""\b(proxima|pular|passa)\b""")) return mediaAction("proxima")
        if (has("""\banterior\b""")) return mediaAction("anterior")
        find("""\b(?:tocar|toca|toque|coloca|coloque|bota|bote|roda|rode|rodar|poe|ponha)\s+(?:a musica\s+|a cancao\s+|o som\s+)?(.+)$""")?.let {
            if (!Regex("""^(uma |a |alguma )?(musica|som)$""").matches(it.groupValues[1])) return playMusic(original(it.groupValues[1]))
            return mediaAction("tocar")
        }
        if (has("""\b(clima|tempo|temperatura|previsao|chover|chuva)\b""")) {
            val w = state.weather ?: return "Ainda não tenho o clima. Preciso do GPS e da internet."
            if (state.screen == Screen.Map) state.showWeather = true
            return "${w.city?.let { "Em $it" } ?: "Aqui"} faz ${w.tempC} graus, ${w.description.lowercase()}. Máxima de ${w.maxC}, mínima de ${w.minC}."
        }
        if (has("""\b(dolar|ibovespa|bolsa)\b""")) {
            val parts = listOfNotNull(
                state.usd?.let { "Dólar a R$ %.2f".format(ptBR, it.price) },
                state.ibov?.let { "Ibovespa em %,.0f pontos".format(ptBR, it.price) },
            )
            return if (parts.isEmpty()) "Ainda não carreguei as cotações." else parts.joinToString(", ") + "."
        }
        if (has("""\b(noticia|noticias|manchete)""")) {
            if (state.news.isEmpty()) return "Ainda não carreguei as notícias."
            return "Principais notícias do g1. " + state.news.take(3).mapIndexed { i, t -> "${i + 1}: $t." }.joinToString(" ")
        }
        if (has("""\b(youtube|netflix|video|filme|serie|assistir)\b""")) return openScreen("video")
        if (has("""\bmapa\b""")) { state.showMusic = false; state.showWeather = false; return openScreen("mapa") }
        if (has("""\b(inicio|tela inicial|voltar)\b""")) return openScreen("inicio")
        if (has("""\b(ajustes|configurac)""")) return openScreen("ajustes")
        find("""\bmodo\s+(dia|noite|claro|escuro)\b""")?.let {
            val day = it.groupValues[1] == "dia" || it.groupValues[1] == "claro"
            state.night = !day
            return if (day) "Modo dia ligado." else "Modo noite ligado."
        }
        if (has("""\b(agenda|compromisso|compromissos|evento|eventos)\b""")) {
            if (!state.calendarAllowed) return "Preciso da permissão da agenda. Toque em permitir nos ajustes."
            val e = state.events.firstOrNull() ?: return "Você não tem nada na agenda nos próximos dias."
            val f = SimpleDateFormat(if (e.allDay) "EEEE, d 'de' MMMM" else "EEEE, d 'de' MMMM 'às' HH:mm", ptBR)
            return "Próximo compromisso: ${e.title}, ${f.format(Date(e.beginMs))}${e.location?.let { ", em $it" } ?: ""}."
        }
        return null
    }

    companion object {
        const val SPOTIFY = "com.spotify.music"
    }
}
