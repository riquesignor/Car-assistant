package com.example.carinterface.ui.car

import androidx.compose.runtime.mutableLongStateOf
import org.maplibre.android.style.layers.SymbolLayer
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.CircleShape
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
    val panels = state.anyPanel

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(if (panels) 8.dp else 0.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(p.mapLand)) {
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
                    Maneuver(state, Modifier.align(Alignment.TopStart).padding(10.dp))
                    Eta(state, route, Modifier.align(Alignment.BottomStart).padding(10.dp))
                }
                else -> {
                    var query by remember { mutableStateOf("") }
                    val top = query.isNotEmpty() || panels
                    EmptyCard(state, query, { query = it }, Modifier.align(if (top) Alignment.TopStart else Alignment.Center).padding(10.dp))
                }
            }

            // canto direito: voz do mapa e botões para reabrir música e clima
            Column(
                Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RoundIcon(
                    if (state.navMuted) CarIcons.SpeakerOff else CarIcons.Speaker,
                    if (state.navMuted) "Ligar a voz do mapa" else "Silenciar a voz do mapa",
                    { actions.toggleNavVoice() },
                    42.dp, 20.dp,
                    bg = if (state.navMuted) p.needle else p.glass,
                    fg = if (state.navMuted) p.needleInk else p.text,
                )
                RoundIcon(CarIcons.Pin, "Salvar este lugar", { actions.markPlace() }, 42.dp, 20.dp, bg = p.glass)
                if (!state.musicOnMap) RoundIcon(CarIcons.Music, "Mostrar a música", { state.hideMapMusic = false; state.showMusic = true }, 42.dp, 19.dp, bg = p.glass)
                if (!state.showWeather) RoundIcon(CarIcons.Sun, "Mostrar o clima", { state.showWeather = true }, 42.dp, 19.dp, bg = p.glass)
            }

            SpeedBadge(state, Modifier.align(Alignment.BottomEnd).padding(10.dp))
        }

        // painéis ao lado: o mapa encolhe para eles caberem sem tampar a rota
        androidx.compose.animation.AnimatedVisibility(
            visible = panels,
            enter = fadeIn() + androidx.compose.animation.expandHorizontally(),
            exit = fadeOut() + androidx.compose.animation.shrinkHorizontally(),
        ) {
            Column(
                Modifier.width(224.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.call != null) CallCard(state, compact = true)
                PanelVisibility(state.musicOnMap) { MusicFloat(state) }
                PanelVisibility(state.showWeather) { WeatherFloat(state) }
            }
        }
    }
}

/** Velocidade pequena no canto do mapa. */
@Composable
private fun SpeedBadge(state: CarState, modifier: Modifier) {
    val p = LocalPalette.current
    Column(
        modifier.size(64.dp).clip(CircleShape).background(p.glass).border(2.dp, if (state.moving) p.needle else p.line, CircleShape),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        T("${state.speed.roundToInt()}", 22.sp, weight = FontWeight.Bold)
        T("km/h", 10.sp, p.muted)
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
    // modo navegação: a câmera segue o carro, inclinada e girada para a direção em que ele anda (como no Maps)
    var follow by remember { mutableStateOf(true) }
    var touchedAt by remember { mutableLongStateOf(0L) }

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
                isCompassEnabled = false
                isLogoEnabled = interactive
                // a atribuição ao OpenStreetMap fica sempre visível, no canto de cima
                isAttributionEnabled = true
                logoGravity = android.view.Gravity.TOP or android.view.Gravity.END
                attributionGravity = android.view.Gravity.TOP or android.view.Gravity.END
                setLogoMargins(0, 16, 64, 0)
                setAttributionMargins(0, 16, 16, 0)
            }
            // se o motorista arrastar o mapa, para de seguir por alguns segundos
            m.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                    follow = false
                    touchedAt = System.currentTimeMillis()
                }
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
                    PropertyFactory.circleColor(sky), PropertyFactory.circleOpacity(0.25f), PropertyFactory.circleRadius(20f),
                    PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP),
                )
            )
            s.addImage("car-arrow", carArrow(sky))
            s.addLayer(
                SymbolLayer("car-dot", "car").withProperties(
                    PropertyFactory.iconImage("car-arrow"),
                    PropertyFactory.iconRotate(org.maplibre.android.style.expressions.Expression.get("bearing")),
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_MAP),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                )
            )
            style = s
        }
    }

    // volta a seguir o carro alguns segundos depois de mexer no mapa
    LaunchedEffect(follow, touchedAt) {
        if (!follow) { kotlinx.coroutines.delay(8_000); if (System.currentTimeMillis() - touchedAt >= 7_900) follow = true }
    }

    // posição do carro e câmera
    LaunchedEffect(style, state.lat, state.lon, state.bearing, follow, state.route, fitted) {
        val s = style ?: return@LaunchedEffect
        val lat = state.lat ?: return@LaunchedEffect
        val lon = state.lon ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>("car")?.setGeoJson(
            org.maplibre.geojson.Feature.fromGeometry(Point.fromLngLat(lon, lat)).apply { addNumberProperty("bearing", state.bearing) }
        )
        val m = map ?: return@LaunchedEffect
        val r = state.route
        if (r != null && interactive) {
            if (!follow || fitted != state.routeStamp) return@LaunchedEffect
            // carro no terço de baixo da tela, olhando para frente
            val h = mapView.height.toDouble().coerceAtLeast(1.0)
            val zoom = when { state.speed > 80 -> 15.6; state.speed > 45 -> 16.4; else -> 17.2 }
            m.easeCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder().target(LatLng(lat, lon)).zoom(zoom).tilt(55.0).bearing(state.bearing.toDouble())
                        .padding(0.0, h * 0.42, 0.0, 0.0).build()
                ),
                900, false,
            )
        } else if (r == null) {
            m.easeCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder().target(LatLng(lat, lon)).zoom(maxOf(m.cameraPosition.zoom, 14.5)).tilt(0.0).bearing(0.0)
                        .padding(0.0, 0.0, 0.0, 0.0).build()
                ),
                800,
            )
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
            val bounds = LatLngBounds.Builder().apply { r.points.forEach { (la, lo) -> include(LatLng(la, lo)) } }.build()
            map?.easeCamera(CameraUpdateFactory.newLatLngBounds(bounds, 80, 120, 80, 120), 900)
            kotlinx.coroutines.delay(3_000)
            follow = true
            fitted = state.routeStamp
        }
    }

    Box(modifier) {
        AndroidView(
            factory = {
                mapView.apply {
                    if (!interactive) importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (interactive && state.route != null && !follow) {
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp).clip(RoundedCornerShape(50)).background(p.text)
                    .clickable { follow = true }.padding(horizontal = 18.dp, vertical = 11.dp)
            ) { T("Centralizar", 15.sp, p.bg, FontWeight.Medium) }
        }
    }
}

/** Seta do carro (aponta para cima; o mapa gira conforme a direção). */
private fun carArrow(color: Int): android.graphics.Bitmap {
    val size = 72
    val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val path = android.graphics.Path().apply {
        moveTo(size * .5f, size * .08f)
        lineTo(size * .86f, size * .88f)
        lineTo(size * .5f, size * .68f)
        lineTo(size * .14f, size * .88f)
        close()
    }
    val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    val stroke = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.color = android.graphics.Color.WHITE; style = android.graphics.Paint.Style.STROKE; strokeWidth = 5f
        strokeJoin = android.graphics.Paint.Join.ROUND
    }
    c.drawPath(path, fill)
    c.drawPath(path, stroke)
    return bmp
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
                (listOf("Casa", "Trabalho") + state.savedPlaces.take(4).map { it.name }).forEach { Chip(it, { actions.navigate(it) }) }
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
        Modifier.fillMaxWidth().clip(glassShape).background(p.glass).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AlbumArt(Modifier.size(38.dp), 10, np?.art)
            Column(Modifier.weight(1f)) {
                T(np?.title ?: "Nada tocando", 14.sp, weight = FontWeight.Medium, maxLines = 1)
                T(np?.artist ?: "Peça uma música", 12.sp, p.muted, maxLines = 1)
            }
            RoundIcon(CarIcons.Close, "Fechar música", { state.showMusic = false; state.hideMapMusic = true }, 26.dp, 14.dp, p.surface2, p.muted, null)
        }
        if (np != null && np.durationMs > 0) {
            SeekBar(state.positionMs, np.durationMs, p.surface2, p.needle, Modifier.fillMaxWidth())
        }
        Transport(state, p.text, p.text, p.bg, small = true)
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
