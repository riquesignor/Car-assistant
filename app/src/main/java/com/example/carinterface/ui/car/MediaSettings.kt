package com.example.carinterface.ui.car

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.carinterface.data.SettingsStore
import kotlin.math.roundToInt

/* ---------------- Vídeo ---------------- */

private data class VideoApp(val id: String, val label: String, val url: String)

/** Apps de vídeo que rodam dentro do painel (sem precisar de DRM, que o navegador embutido não tem). */
private val videoApps = listOf(
    VideoApp("youtube", "YouTube", "https://m.youtube.com"),
    VideoApp("twitch", "Twitch", "https://m.twitch.tv"),
    VideoApp("pluto", "Pluto TV", "https://pluto.tv/br/live-tv"),
)

@Composable
fun MediaScreen(state: CarState) {
    val p = LocalPalette.current
    // sem GPS não dá para saber se o carro está parado: por segurança, bloqueia
    val locked = state.moving || !state.gpsAllowed
    LaunchedEffect(locked) { if (locked) state.videoFullscreen = false }
    val full = state.videoFullscreen
    val app = videoApps.firstOrNull { it.id == state.videoApp } ?: videoApps.first()

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (full) 0.dp else 10.dp)) {
        if (!full) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            videoApps.forEach { v ->
                val on = v.id == app.id
                Box(
                    Modifier.size(width = 76.dp, height = 48.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (on) p.surface2 else p.surface)
                        .border(2.dp, if (on) p.sky else p.line, RoundedCornerShape(16.dp))
                        .clickable { state.videoApp = v.id },
                    contentAlignment = Alignment.Center,
                ) { AppLogo(v.id, Modifier.size(width = 44.dp, height = 30.dp)) }
            }
            Spacer(Modifier.weight(1f))
            if (locked) T(if (!state.gpsAllowed) "Sem GPS: vídeo bloqueado" else "Carro em movimento", 13.sp, p.needle)
            else Box(
                Modifier.height(48.dp).clip(RoundedCornerShape(16.dp)).background(p.surface2)
                    .clickable { state.videoFullscreen = true }.padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) { T("Tela cheia", 15.sp, weight = FontWeight.Medium) }
        }
        Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(if (full) 0.dp else 24.dp)).background(Color.Black)) {
            androidx.compose.runtime.key(app.id) {
                WebVideo(app, state, locked, { state.videoFullscreen = it }, full, Modifier.fillMaxSize())
            }
            if (locked) LockOverlay(state)
            if (full) {
                // sair da tela cheia: toque aqui ou diga "Quinta-feira, sair da tela cheia"
                RoundIcon(
                    CarIcons.Close, "Sair da tela cheia", { state.videoFullscreen = false },
                    40.dp, 18.dp, Color.Black.copy(alpha = .55f), Color.White, null,
                    Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
                )
            }
        }
    }
}

/** Logos desenhados (formas simples), para as abas não precisarem de texto. */
@Composable
private fun AppLogo(id: String, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width; val h = size.height
        when (id) {
            "youtube" -> {
                drawRoundRect(Color(0xFFFF0033), cornerRadius = androidx.compose.ui.geometry.CornerRadius(h * .28f))
                val tri = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * .40f, h * .28f); lineTo(w * .66f, h * .5f); lineTo(w * .40f, h * .72f); close()
                }
                drawPath(tri, Color.White)
            }
            "twitch" -> {
                val purple = Color(0xFF9146FF)
                val body = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * .26f, 0f); lineTo(w * .82f, 0f); lineTo(w * .82f, h * .62f); lineTo(w * .62f, h * .82f)
                    lineTo(w * .48f, h * .82f); lineTo(w * .36f, h); lineTo(w * .36f, h * .82f); lineTo(w * .26f, h * .82f); close()
                }
                drawPath(body, purple)
                drawRect(Color.White, androidx.compose.ui.geometry.Offset(w * .46f, h * .2f), androidx.compose.ui.geometry.Size(w * .06f, h * .28f))
                drawRect(Color.White, androidx.compose.ui.geometry.Offset(w * .62f, h * .2f), androidx.compose.ui.geometry.Size(w * .06f, h * .28f))
            }
            else -> {
                drawRoundRect(Color(0xFFFFF200), cornerRadius = androidx.compose.ui.geometry.CornerRadius(h * .2f))
                drawCircle(Color(0xFF1B1B1B), h * .22f, androidx.compose.ui.geometry.Offset(w * .5f, h * .5f))
                drawCircle(Color(0xFFFFF200), h * .09f, androidx.compose.ui.geometry.Offset(w * .5f, h * .5f))
            }
        }
    }
}

/** Site de vídeo dentro do app; pausa sozinho quando o carro anda. YouTube em modo escuro. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebVideo(app: VideoApp, state: CarState, locked: Boolean, onFullscreen: (Boolean) -> Unit, full: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    // quando o player pede tela cheia, ele entrega um "custom view" com o vídeo
    var custom by remember { mutableStateOf<android.view.View?>(null) }
    var customCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var pendingClick by remember { mutableStateOf(false) }
    val web = remember {
        // modo escuro do YouTube (preferência "f6=400" que o próprio site usa)
        android.webkit.CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setCookie("https://m.youtube.com", "PREF=f6=400&hl=pt-BR; domain=.youtube.com; path=/")
        }
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.ALGORITHMIC_DARKENING)) {
                androidx.webkit.WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, true)
            }
            setBackgroundColor(android.graphics.Color.BLACK)
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (pendingClick) view?.postDelayed({ clickFirstVideo(this@apply) { pendingClick = false } }, 2_500)
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: android.view.View?, callback: CustomViewCallback?) {
                    custom = view; customCallback = callback; onFullscreen(true)
                }
                override fun onHideCustomView() {
                    custom = null; customCallback = null; onFullscreen(false)
                }
            }
            loadUrl(app.url)
        }
    }
    DisposableEffect(Unit) { onDispose { web.stopLoading(); web.destroy() } }
    LaunchedEffect(locked) {
        if (locked) {
            web.evaluateJavascript("document.querySelectorAll('video').forEach(function(v){v.pause()})", null)
            web.onPause()
        } else {
            web.onResume()
        }
    }
    // pedido por voz: "abre o YouTube e roda o primeiro vídeo" / "toca vídeo de ..."
    LaunchedEffect(state.videoStamp) {
        val q = state.videoQuery ?: return@LaunchedEffect
        if (app.id != "youtube" || locked) return@LaunchedEffect
        state.videoQuery = null
        if (q.isBlank()) clickFirstVideo(web) {}
        else {
            pendingClick = true
            web.loadUrl("https://m.youtube.com/results?search_query=" + java.net.URLEncoder.encode(q, "UTF-8"))
        }
    }
    LaunchedEffect(full) {
        if (!full && custom != null) { customCallback?.onCustomViewHidden(); custom = null; customCallback = null }
    }
    Box(modifier) {
        AndroidView(factory = { web }, modifier = Modifier.fillMaxSize())
        val c = custom
        if (c != null) androidx.compose.runtime.key(c) {
            AndroidView(factory = { (c.parent as? android.view.ViewGroup)?.removeView(c); c }, modifier = Modifier.fillMaxSize().background(Color.Black))
        }
    }
}

/** Abre o primeiro vídeo da página do YouTube (tenta algumas vezes enquanto a lista carrega). */
private fun clickFirstVideo(web: WebView, tries: Int = 6, done: () -> Unit) {
    web.evaluateJavascript(
        "(function(){var a=document.querySelector('a[href*=\"/watch?v=\"]');if(a){location.href=a.href;return 'ok'}return 'no'})()"
    ) { r ->
        if (r?.contains("ok") == true || tries <= 1) done()
        else web.postDelayed({ clickFirstVideo(web, tries - 1, done) }, 1_000)
    }
}

@Composable
private fun LockOverlay(state: CarState) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    Box(
        Modifier.fillMaxSize().background(Color(0xF20F1A33))
            // engole os toques para ninguém dar play por baixo
            .clickable(remember { MutableInteractionSource() }, null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(p.needle), contentAlignment = Alignment.Center) {
                Icon(CarIcons.Lock, null, tint = p.needleInk, modifier = Modifier.size(30.dp))
            }
            if (!state.gpsAllowed) {
                T("Vídeo precisa do GPS", 20.sp, Color.White, FontWeight.Medium)
                T("Sem localização não dá para saber se o carro está parado.", 14.sp, Color.White.copy(alpha = .75f))
                Spacer(Modifier.height(4.dp))
                Chip("Permitir localização", { actions.requestPermissions() })
            } else {
                T("Vídeo pausado enquanto o carro anda", 20.sp, Color.White, FontWeight.Medium)
                T("Ele volta quando você parar.", 14.sp, Color.White.copy(alpha = .75f))
            }
        }
    }
}

/* ---------------- Ajustes ---------------- */

private data class FieldSpec(val key: String, val label: String, val secret: Boolean, val hint: String)

private val fields = listOf(
    FieldSpec("name", "Seu nome", false, "Como o painel chama você"),
    FieldSpec("gemini", "Chave do Gemini", true, "aistudio.google.com, grátis"),
    FieldSpec("casa", "Endereço de casa", false, "Rua, número, cidade"),
    FieldSpec("trabalho", "Endereço do trabalho", false, "Rua, número, cidade"),
    FieldSpec("spotify_client", "Spotify Client ID", false, "developer.spotify.com (opcional)"),
)

@Composable
fun SettingsScreen(state: CarState, prefs: SettingsStore) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    val values = remember { fields.associate { it.key to mutableStateOf(prefs.getString(it.key)) } }

    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)).background(p.surface)
            .imePadding()
            .verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        T("Ajustes", 24.sp, weight = FontWeight.Medium)
        T("Tudo fica salvo só neste celular. A chave e os endereços são guardados cifrados.", 13.sp, p.muted)
        fields.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                pair.forEach { f ->
                    Field(f.label, f.hint, values.getValue(f.key).value, f.secret, Modifier.weight(1f)) { values.getValue(f.key).value = it }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.clip(RoundedCornerShape(14.dp)).background(p.surface2).clickable {
                    fields.forEach { values.getValue(it.key).value = prefs.getString(it.key) }
                }.padding(horizontal = 18.dp, vertical = 12.dp)
            ) { T("Descartar", 14.sp, weight = FontWeight.Medium) }
            Box(
                Modifier.clip(RoundedCornerShape(14.dp)).background(p.needle).clickable {
                    prefs.putAll(values.mapValues { it.value.value.trim() })
                    state.userName = values.getValue("name").value.trim()
                    state.showToast("Ajustes salvos")
                }.padding(horizontal = 18.dp, vertical = 12.dp)
            ) { T("Salvar ajustes", 14.sp, p.needleInk, FontWeight.Medium) }
        }

        T("Permissões", 15.sp, weight = FontWeight.Medium)
        StatusRow(
            "Localização, contatos e ligações",
            if (state.gpsAllowed) "Localização liberada" else "Sem localização: mapa, clima e velocidade não funcionam",
            state.gpsAllowed, "Permitir",
        ) { actions.requestPermissions() }
        StatusRow(
            "Controle de música",
            if (state.mediaAccess) "Liberado: o painel vê e controla o Spotify e outros players" else "Precisa de “acesso às notificações”",
            state.mediaAccess, "Ativar",
        ) { actions.requestMediaAccess() }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface2).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (state.wakeEnabled && state.wakeReady) p.up else p.needle))
            Column(Modifier.weight(1f)) {
                T("Chamar dizendo “Quinta-feira”", 14.sp, weight = FontWeight.Medium)
                T(state.wakeStatus.ifBlank { "Escuta só essa palavra, offline, sem mandar áudio para a internet" }, 13.sp, p.muted)
            }
            Chip(if (state.wakeEnabled) "Ligada" else "Desligada", { actions.setWake(!state.wakeEnabled) })
        }
        StatusRow(
            "Agenda",
            if (state.calendarAllowed) "Liberada: os próximos compromissos aparecem no início" else "Precisa da permissão da agenda",
            state.calendarAllowed, "Permitir",
        ) { actions.requestPermissions() }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface2).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (state.spotifyConnected) p.up else p.needle))
            Column(Modifier.weight(1f)) {
                T("Conta do Spotify", 14.sp, weight = FontWeight.Medium)
                T(
                    when {
                        state.spotifyConnected -> "Conectada: recentes, curtidas e playlists na tela de músicas"
                        prefs.getString("spotify_client").isBlank() -> "Coloque o Client ID acima e salve para conectar"
                        else -> "Não conectada"
                    },
                    13.sp, p.muted,
                )
            }
            if (state.spotifyConnected) Chip("Desconectar", { actions.disconnectSpotify() })
            else Chip("Conectar", {
                prefs.putString("spotify_client", values.getValue("spotify_client").value.trim())
                actions.connectSpotify()
            })
        }
        StatusRow(
            "Assistente",
            if (prefs.getString("gemini").isNotBlank()) "Usando o Gemini" else "Sem chave do Gemini: entende só comandos simples",
            prefs.getString("gemini").isNotBlank(), null,
        ) {}

        Row(verticalAlignment = Alignment.CenterVertically) {
            T("Modo noite", 15.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Chip(if (state.night) "Ligado" else "Desligado", { state.night = !state.night })
        }
        T("Mapas © OpenStreetMap (OpenFreeMap) · Rotas OSRM · Clima Open-Meteo · Cotações Yahoo Finance · Notícias g1", 12.sp, p.muted)
    }
}

@Composable
private fun StatusRow(title: String, detail: String, ok: Boolean, button: String?, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface2).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (ok) p.up else p.needle))
        Column(Modifier.weight(1f)) {
            T(title, 14.sp, weight = FontWeight.Medium)
            T(detail, 13.sp, p.muted)
        }
        if (button != null && !ok) Chip(button, onClick)
    }
}

@Composable
private fun Field(label: String, hint: String, value: String, secret: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
    val p = LocalPalette.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        T(label, 13.sp, p.muted)
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = TextStyle(color = p.text, fontSize = 15.sp),
            cursorBrush = SolidColor(p.needle),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Box(
                    Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(p.surface2)
                        .border(1.dp, p.line, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) T(hint, 14.sp, p.muted.copy(alpha = .7f), maxLines = 1)
                    inner()
                }
            },
        )
    }
}

