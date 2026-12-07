package com.example.carinterface.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.carinterface.data.SpotifyItem

private val shape = RoundedCornerShape(22.dp)
private const val LOCAL_TAB = "Neste celular"

/**
 * Biblioteca de músicas: as tocadas recentemente, mais ouvidas, curtidas e playlists da conta do Spotify.
 * Sem conta conectada, mostra o que já tocou neste celular. Tocar não tira o motorista do painel.
 */
@Composable
fun MusicScreen(state: CarState) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    val tabs = if (state.spotifyConnected) listOf("Recentes", "Mais ouvidas", "Curtidas", "Playlists", LOCAL_TAB) else listOf(LOCAL_TAB)
    val tab = if (state.spotifyTab in tabs) state.spotifyTab else tabs.first()
    LaunchedEffect(tab, state.spotifyConnected) { actions.loadSpotify(tab) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            T("Músicas", 22.sp, weight = FontWeight.Medium)
            Spacer(Modifier.width(14.dp))
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tabs.forEach { t -> Tab(t, t == tab) { actions.loadSpotify(t) } }
            }
            if (state.spotifyConnected && tab != LOCAL_TAB) {
                Spacer(Modifier.width(8.dp))
                RoundIcon(CarIcons.Next, "Atualizar", { actions.loadSpotify(tab, force = true) }, 36.dp, 17.dp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val items = if (tab == LOCAL_TAB) state.history else state.spotifyItems[tab].orEmpty()
                when {
                    tab != LOCAL_TAB && state.spotifyLoading && items.isEmpty() -> Message("Carregando do Spotify…")
                    tab != LOCAL_TAB && state.spotifyError != null -> Message(state.spotifyError ?: "", "Tentar de novo") { actions.loadSpotify(tab, force = true) }
                    items.isEmpty() && tab == LOCAL_TAB && !state.spotifyConnected -> ConnectCard(state)
                    items.isEmpty() -> Message(if (tab == LOCAL_TAB) "As músicas que tocarem aparecem aqui." else "Nada aqui ainda.")
                    else -> LazyVerticalGrid(
                        columns = GridCells.Adaptive(220.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(items, key = { it.uri + it.title }) { item ->
                            val current = state.nowPlaying?.title?.equals(item.title, ignoreCase = true) == true
                            Track(item, current) { actions.playItem(item) }
                        }
                    }
                }
            }
            NowPlayingPanel(state, Modifier.width(230.dp).fillMaxHeight())
        }
    }
}

@Composable
private fun Tab(label: String, active: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) p.text else p.surface)
            .border(1.dp, p.line, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) { T(label, 14.sp, if (active) p.bg else p.text, FontWeight.Medium, maxLines = 1) }
}

@Composable
private fun Track(item: SpotifyItem, current: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (current) p.surface2 else p.surface)
            .border(1.dp, if (current) p.sky else p.line, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (item.imageUrl != null) RemoteImage(item.imageUrl, Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)))
        else Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(p.surface2), contentAlignment = Alignment.Center) {
            Icon(CarIcons.Music, null, tint = p.muted, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            T(item.title, 15.sp, weight = FontWeight.Medium, maxLines = 1)
            T((if (item.isPlaylist) "Playlist · " else "") + item.subtitle, 13.sp, p.muted, maxLines = 1)
        }
        Icon(if (current) CarIcons.Speaker else CarIcons.Play, "Tocar", tint = if (current) p.sky else p.muted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun Message(text: String, button: String? = null, onClick: () -> Unit = {}) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        T(text, 16.sp, p.muted)
        if (button != null) { Spacer(Modifier.height(12.dp)); Chip(button, onClick) }
    }
}

@Composable
private fun ConnectCard(state: CarState) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    Column(
        Modifier.fillMaxSize().clip(shape).background(p.surface).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        T("Conecte sua conta do Spotify", 19.sp, weight = FontWeight.Medium)
        T(
            "Assim aparecem aqui as músicas tocadas recentemente, as mais ouvidas, as curtidas e suas playlists. " +
                "Toque em uma e ela começa a tocar, sem sair do painel.",
            14.sp, p.muted,
        )
        T("Sem conectar, esta lista mostra o que já tocou neste celular.", 13.sp, p.muted)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Conectar Spotify", { actions.connectSpotify() })
            Chip("Abrir Spotify", { actions.openMusicApp() })
        }
    }
}

@Composable
private fun NowPlayingPanel(state: CarState, modifier: Modifier) {
    val actions = LocalActions.current
    val np = state.nowPlaying
    Column(
        modifier.clip(shape).background(Color(0xFF1C1030)).padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AlbumArt(Modifier.size(118.dp), 18, np?.art)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            T(np?.title ?: if (state.mediaAccess) "Nada tocando" else "Controle de música desligado", 17.sp, Color.White, FontWeight.Medium, maxLines = 1)
            T(np?.artist ?: if (state.mediaAccess) "Escolha uma música" else "Ative nos ajustes", 13.sp, Color.White.copy(alpha = .7f), maxLines = 1)
        }
        SeekBar(state.positionMs, np?.durationMs ?: 0, Color.White.copy(alpha = .22f), Color.White, Modifier.fillMaxWidth(), showTimes = true)
        if (state.mediaAccess) Transport(state, Color.White, Color.White, Color(0xFF1C1030))
        else Chip("Ativar", { actions.requestMediaAccess() })
    }
}
