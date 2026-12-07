package com.example.carinterface.ui.car

import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import android.view.View
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.carinterface.data.NavRoute
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val glassShape = RoundedCornerShape(22.dp)

// Mapas gratuitos do OpenFreeMap (dados do OpenStreetMap), sem chave.
private const val STYLE_NIGHT = "https://tiles.openfreemap.org/styles/fiord"
private const val STYLE_DAY = "https://tiles.openfreemap.org/styles/liberty"

@Composable
fun MapScreen(state: CarState) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    val route = state.route

    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)).background(p.mapLand)) {
        LiveMap(state, interactive = true, modifier = Modifier.fillMaxSize())

        when {
            !state.gpsAllowed -> InfoCard(
                "Localização desligada",
                "O mapa, a velocidade e o clima precisam da sua localização.",
                "Permitir", Modifier.align(Alignment.Center),
            )
            !state.hasFix -> InfoCard(
                "Procurando o GPS…",
                "Em lugar aberto o sinal chega mais rápido.",
                null, Modifier.align(Alignment.Center),
            )
            route != null -> {
                Maneuver(state, Modifier.align(Alignment.TopStart).padding(12.dp))
                Eta(state, route, Modifier.align(Alignment.BottomStart).padding(12.dp))
            }
            else -> {
                var query by remember { mutableStateOf("") }
                val top = query.isNotEmpty() || state.anyPanel
                EmptyCard(state, query, { query = it }, Modifier.align(if (top) Alignment.TopStart else Alignment.Center).padding(12.dp))
            }
        }

        // liga/desliga a voz das instruções (abaixo do logo do mapa)
        RoundIcon(
            if (state.navMuted) CarIcons.SpeakerOff else CarIcons.Speaker,
            if (state.navMuted) "Ligar a voz do mapa" else "Silenciar a voz do mapa",
            { actions.toggleNavVoice() },
            44.dp, 21.dp,
            bg = if (state.navMuted) p.needle else p.glass,
            fg = if (state.navMuted) p.needleInk else p.text,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 12.dp),
        )

        Column(
            Modifier.align(Alignment.BottomEnd).padding(12.dp).width(262.dp).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
        ) {
            PanelVisibility(state.musicOnMap) { MusicFloat(state) }
            PanelVisibility(state.showWeather) { WeatherFloat(state) }
        }
    }
}

/** Mapa real (MapLibre). Mostra a posição do carro e a rota, se houver. */
@Composable
fun LiveMap(state: CarState, interactive: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val p = LocalPalette.current
    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(null) }
    }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var fitted by remember { mutableIntStateOf(-1) }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(Unit) {
        mapView.getMapAsync { m ->
            m.uiSettings.apply {
                setAllGesturesEnabled(interactive)
                isCompassEnabled = interactive
                isLogoEnabled = interactive
                // a atribuição ao OpenStreetMap fica sempre visível, no canto de cima
                isAttributionEnabled = true
                logoGravity = android.view.Gravity.TOP or android.view.Gravity.END
                attributionGravity = android.view.Gravity.TOP or android.view.Gravity.END
                setLogoMargins(0, 16, 64, 0)
                setAttributionMargins(0, 16, 16, 0)
            }
            m.cameraPosition = CameraPosition.Builder()
                .target(LatLng(state.lat ?: -14.2, state.lon ?: -51.9))
                .zoom(if (state.hasFix) 15.0 else 3.0)
                .build()
            map = m
        }
    }

    // estilo dia/noite; ao trocar, as camadas são recriadas
    val needle = p.needle.toArgb()
    val sky = p.sky.toArgb()
    LaunchedEffect(map, state.night) {
        val m = map ?: return@LaunchedEffect
        style = null
        m.setStyle(Style.Builder().fromUri(if (state.night) STYLE_NIGHT else STYLE_DAY)) { s ->
            s.addSource(GeoJsonSource("route"))
            s.addSource(GeoJsonSource("car"))
            s.addLayer(
                LineLayer("route-glow", "route").withProperties(
                    PropertyFactory.lineColor(needle), PropertyFactory.lineOpacity(0.25f), PropertyFactory.lineWidth(14f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                )
            )
            s.addLayer(
                LineLayer("route-line", "route").withProperties(
                    PropertyFactory.lineColor(needle), PropertyFactory.lineWidth(6f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                )
            )
            s.addLayer(
                CircleLayer("car-halo", "car").withProperties(
                    PropertyFactory.circleColor(sky), PropertyFactory.circleOpacity(0.25f), PropertyFactory.circleRadius(16f),
                )
            )
            s.addLayer(
                CircleLayer("car-dot", "car").withProperties(
                    PropertyFactory.circleColor(sky), PropertyFactory.circleRadius(7f),
                    PropertyFactory.circleStrokeColor(android.graphics.Color.WHITE), PropertyFactory.circleStrokeWidth(2.5f),
                )
            )
            style = s
        }
    }

    // posição do carro
    LaunchedEffect(style, state.lat, state.lon) {
        val s = style ?: return@LaunchedEffect
        val lat = state.lat ?: return@LaunchedEffect
        val lon = state.lon ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>("car")?.setGeoJson(Point.fromLngLat(lon, lat))
        val m = map ?: return@LaunchedEffect
        // com rota: enquadra a rota uma vez; depois segue o carro quando ele anda
        val r = state.route
        if (r == null || (fitted == state.routeStamp && state.moving)) {
            val zoom = if (r != null) 16.0 else maxOf(m.cameraPosition.zoom, 14.5)
            m.easeCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), zoom), 800)
        }
    }

    // rota
    LaunchedEffect(style, state.route, state.routeStamp) {
        val s = style ?: return@LaunchedEffect
        val src = s.getSourceAs<GeoJsonSource>("route") ?: return@LaunchedEffect
        val r: NavRoute? = state.route
        if (r == null || r.points.size < 2) {
            src.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
            return@LaunchedEffect
        }
        src.setGeoJson(LineString.fromLngLats(r.points.map { (la, lo) -> Point.fromLngLat(lo, la) }))
        if (fitted != state.routeStamp) {
            fitted = state.routeStamp
            val bounds = LatLngBounds.Builder().apply { r.points.forEach { (la, lo) -> include(LatLng(la, lo)) } }.build()
            map?.easeCamera(CameraUpdateFactory.newLatLngBounds(bounds, 80, 120, 80, 120), 900)
        }
    }

    AndroidView(
        factory = {
            mapView.apply {
                if (!interactive) importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
        },
        modifier = modifier,
    )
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
private fun InfoCard(title: String, body: String, button: String?, modifier: Modifier) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    Column(
        modifier.width(340.dp).clip(RoundedCornerShape(24.dp)).background(p.glass).padding(horizontal = 22.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        T(title, 21.sp, weight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        androidx.compose.material3.Text(body, color = p.muted, fontSize = 14.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)
        if (button != null) {
            Spacer(Modifier.height(14.dp))
            Chip(button, { actions.requestPermissions() })
        }
    }
}

@Composable
private fun Maneuver(state: CarState, modifier: Modifier) {
    val p = LocalPalette.current
    Row(
        modifier.widthIn(max = 460.dp).clip(RoundedCornerShape(20.dp)).background(p.needle)
            .padding(start = 14.dp, end = 18.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TurnIcon(state.nextModifier, p.needleInk)
        Column {
            T(km(state.nextDistanceM), 24.sp, p.needleInk, FontWeight.Bold)
            T(state.nextInstruction, 15.sp, p.needleInk, FontWeight.Medium, maxLines = 2)
        }
    }
}

/** Seta da manobra: direita, esquerda (espelhada) ou em frente. */
@Composable
private fun TurnIcon(modifier: String?, tint: Color) {
    val left = modifier?.contains("left") == true
    val straight = modifier == null || modifier == "straight"
    if (straight) {
        Canvas(Modifier.size(34.dp)) {
            val w = size.width
            val h = size.height
            val path = Path().apply {
                moveTo(w * .5f, h * .9f); lineTo(w * .5f, h * .15f)
                moveTo(w * .25f, h * .38f); lineTo(w * .5f, h * .12f); lineTo(w * .75f, h * .38f)
            }
            drawPath(path, tint, style = Stroke(w * .1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    } else {
        Icon(CarIcons.Turn, null, tint = tint, modifier = Modifier.size(34.dp).graphicsLayer { scaleX = if (left) -1f else 1f })
    }
}

@Composable
private fun Eta(state: CarState, route: NavRoute, modifier: Modifier) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    val arrive = SimpleDateFormat("HH:mm", Locale.forLanguageTag("pt-BR"))
        .format(Date(System.currentTimeMillis() + (state.remainingS * 1000).toLong()))
    Row(
        modifier.widthIn(max = 540.dp).clip(RoundedCornerShape(20.dp)).background(p.glass)
            .padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            T(arrive, 26.sp, weight = FontWeight.Medium)
            T("chegada", 12.5.sp, p.muted)
        }
        Column(Modifier.weight(1f, fill = false)) {
            T(route.dest, 14.sp, weight = FontWeight.Medium, maxLines = 1)
            T("${km(state.remainingM)}, ${minutes(state.remainingS)}", 14.sp, p.muted, maxLines = 1)
        }
        Box(
            Modifier.clip(RoundedCornerShape(14.dp)).background(p.surface2).clickable { actions.openInGoogleMaps() }
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) { T("Google Maps", 14.sp, weight = FontWeight.Medium) }
        Box(
            Modifier.clip(RoundedCornerShape(14.dp)).background(p.surface2).clickable { actions.endRoute() }
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) { T("Encerrar", 14.sp, weight = FontWeight.Medium) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyCard(state: CarState, query: String, onQuery: (String) -> Unit, modifier: Modifier) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    val centered = !state.anyPanel && query.isEmpty()
    Column(
        modifier.width(if (centered) 380.dp else 340.dp).clip(RoundedCornerShape(24.dp)).background(p.glass)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        val keyboard = LocalSoftwareKeyboardController.current
        if (query.isEmpty() || state.routing) {
            T(if (state.routing) "Calculando a rota…" else "Para onde vamos?", 20.sp, weight = FontWeight.Medium)
            Spacer(Modifier.height(10.dp))
        }
        BasicTextField(
            value = query,
            onValueChange = { onQuery(it); actions.searchPlaces(it) },
            singleLine = true,
            textStyle = TextStyle(color = p.text, fontSize = 16.sp),
            cursorBrush = SolidColor(p.sky),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); actions.searchPlaces(query) }),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Row(
                    Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp)).background(p.surface)
                        .border(1.dp, p.line, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(CarIcons.Search, null, tint = p.muted, modifier = Modifier.size(18.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) T("Buscar endereço ou lugar", 16.sp, p.muted, maxLines = 1)
                        inner()
                    }
                    if (query.isNotEmpty()) {
                        Icon(CarIcons.Close, "Limpar busca", tint = p.muted,
                            modifier = Modifier.size(18.dp).clickable { onQuery(""); actions.searchPlaces("") })
                    }
                }
            },
        )
        if (query.isEmpty()) {
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Casa", "Trabalho").forEach { Chip(it, { actions.navigate(it) }) }
            }
        } else {
            Spacer(Modifier.height(8.dp))
            when {
                state.searching && state.searchResults.isEmpty() -> T("Buscando…", 14.sp, p.muted)
                query.trim().length < 3 -> T("Digite pelo menos 3 letras", 14.sp, p.muted)
                state.searchDone && state.searchResults.isEmpty() -> T("Nada encontrado", 14.sp, p.muted)
                else -> Column(Modifier.heightIn(max = 210.dp).verticalScroll(rememberScrollState())) {
                    state.searchResults.forEach { place ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable { keyboard?.hide(); onQuery(""); actions.navigateTo(place) }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(CarIcons.Nav, null, tint = p.sky, modifier = Modifier.size(18.dp))
                            Column(Modifier.weight(1f)) {
                                T(place.name, 15.sp, weight = FontWeight.Medium, maxLines = 1)
                                if (place.detail.isNotBlank()) T(place.detail, 12.5.sp, p.muted, maxLines = 1)
                            }
                            val lat = state.lat
                            val lon = state.lon
                            if (lat != null && lon != null) {
                                T(km(com.example.carinterface.data.distanceM(lat, lon, place.lat, place.lon)), 12.5.sp, p.muted)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicFloat(state: CarState) {
    val p = LocalPalette.current
    val np = state.nowPlaying
    Column(
        Modifier.fillMaxWidth().clip(glassShape).background(p.glass).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AlbumArt(Modifier.size(46.dp), 12, np?.art)
            Column(Modifier.weight(1f)) {
                T(np?.title ?: "Nada tocando", 16.sp, weight = FontWeight.Medium, maxLines = 1)
                T(np?.artist ?: "Peça uma música", 13.sp, p.muted, maxLines = 1)
            }
            RoundIcon(CarIcons.Close, "Fechar música", { state.showMusic = false; state.hideMapMusic = true }, 30.dp, 16.dp, p.surface2, p.muted, null)
        }
        if (np != null && np.durationMs > 0) {
            SeekBar(state.positionMs, np.durationMs, p.surface2, p.needle, Modifier.fillMaxWidth())
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Transport(state, p.text, p.text, p.bg) }
    }
}

@Composable
private fun WeatherFloat(state: CarState) {
    val p = LocalPalette.current
    val w = state.weather
    Row(
        Modifier.fillMaxWidth().clip(glassShape).background(p.glass).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        WeatherGlyph(w, Modifier.size(40.dp))
        Column(Modifier.weight(1f)) {
            T(w?.let { "${it.tempC}°" } ?: "--", 26.sp, weight = FontWeight.Medium)
            T(w?.let { it.description + (it.city?.let { c -> " em $c" } ?: "") } ?: "Sem dados do clima", 13.sp, p.muted, maxLines = 1)
        }
        RoundIcon(CarIcons.Close, "Fechar clima", { state.showWeather = false }, 30.dp, 16.dp, p.surface2, p.muted, null)
    }
}
