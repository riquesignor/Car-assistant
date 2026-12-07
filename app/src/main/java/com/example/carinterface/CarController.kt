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
import android.os.Bundle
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
        if (loc.hasBearing()) state.bearing = loc.bearing
        lastFix = loc
        lastFixAt = now

        if (weatherAt == null || weatherAt!!.distanceTo(loc) > 3_000) scope.launch { maybeRefreshWeather(force = true) }
        updateNavigation(loc)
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

    private suspend fun refreshNews() {
        runCatching { withContext(Dispatchers.IO) { fetchNews() } }.onSuccess { if (it.isNotEmpty()) state.news = it }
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
        val sp = spotifySession()
        if (sp != null) {
            val actions = sp.playbackState?.actions ?: 0L
            if (uri != null && actions and PlaybackState.ACTION_PLAY_FROM_URI != 0L) {
                sp.transportControls.playFromUri(Uri.parse(uri), Bundle()); return "Tocando $query."
            }
            if (actions == 0L || actions and PlaybackState.ACTION_PLAY_FROM_SEARCH != 0L) {
                sp.transportControls.playFromSearch(query, Bundle()); return "Tocando $query."
            }
        }
        if (uri != null && spotify.connected) {
            when (withContext(Dispatchers.IO) { spotify.play(uri) }) {
                PlayResult.Ok -> return "Tocando $query."
                PlayResult.NeedsPremium, PlayResult.NoDevice, PlayResult.Failed -> Unit
            }
        }
        val intent = if (uri != null) Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(SPOTIFY)
        else Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(SearchManager.QUERY, query)
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            setPackage(SPOTIFY)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(intent)
            bringBack()
            "Tocando $query no Spotify."
        } catch (_: ActivityNotFoundException) {
            "O Spotify não está instalado."
        }
    }

    /** Volta para o painel depois que o Spotify abriu para começar a tocar. */
    private fun bringBack() {
        scope.launch {
            delay(2_500)
            runCatching {
                ctx.startActivity(
                    Intent(ctx, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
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
            "pausar", "pause", "parar" -> { tc.pause(); "Música pausada." }
            "tocar", "play", "retomar", "continuar" -> { tc.play(); "Voltando a tocar." }
            "proxima", "next", "pular" -> { tc.skipToNext(); "Próxima música." }
            "anterior", "previous", "voltar" -> { tc.skipToPrevious(); "Música anterior." }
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
        state.thinking = true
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
            state.reply = answer
            state.replyStamp++
            onSpeak(answer)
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
        return reply.speech?.trim()?.takeIf { it.isNotEmpty() && results.none { r -> r.startsWith("!") } }
            ?: results.joinToString(" ") { it.removePrefix("!") }.ifBlank { "Pronto." }
    }

    /** Executa uma ferramenta. Resultado começando com "!" indica falha, que deve ser falada no lugar do texto do modelo. */
    private suspend fun execute(call: ToolCall): String {
        fun arg(n: String) = (call.args[n] as? String)?.trim().orEmpty()
        return when (call.name) {
            "navegarPara" -> startRoute(arg("destino")).let { if (it.startsWith("Indo")) it else "!$it" }
            "encerrarRota" -> { endRoute(); "Rota encerrada." }
            "tocarMusica" -> playMusic(arg("consulta"))
            "controlarMusica" -> mediaAction(arg("acao"))
            "ligarPara" -> call(arg("contato")).let { if (it.startsWith("Ligando") || it.startsWith("Abri")) it else "!$it" }
            "abrirTela" -> openScreen(arg("tela"))
            "mudarTema" -> { val day = normalize(arg("modo")) in setOf("dia", "claro"); state.night = !day; if (day) "Modo dia." else "Modo noite." }
            else -> "!Não sei fazer isso ainda."
        }
    }

    private fun openScreen(name: String): String = when (normalize(name)) {
        "mapa" -> { state.screen = Screen.Map; "Abrindo o mapa." }
        "video", "youtube", "netflix" -> {
            state.screen = Screen.Media
            if (state.moving) "O vídeo fica bloqueado enquanto o carro anda." else "Abrindo o vídeo."
        }
        "ajustes", "configuracoes" -> { state.screen = Screen.Settings; "Abrindo os ajustes." }
        "musica", "musicas", "spotify" -> { state.screen = Screen.Music; "Abrindo as músicas." }
        "clima", "previsao", "tempo" -> { openWeather(); "Abrindo a previsão do tempo." }
        else -> { state.screen = Screen.Home; "Voltando ao início." }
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
        find("""\b(?:tocar|toca|toque|coloca|bota)\s+(.+)$""")?.let {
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
            return state.news.firstOrNull()?.let { "Do g1: $it" } ?: "Ainda não carreguei as notícias."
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
