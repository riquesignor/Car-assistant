package com.example.carinterface.data

import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Fontes de dados reais, todas gratuitas e sem chave:
 *  - Clima: Open-Meteo            - Cotações: Yahoo Finance (^BVSP e BRL=X)
 *  - Notícias: RSS do g1           - Endereços: Photon (OpenStreetMap)
 *  - Rotas: OSRM (OpenStreetMap)
 * Todas as funções fazem rede: chame fora da thread principal.
 */

private const val UA = "CarAssistant/1.0 (Android; projeto de portfolio)"

fun httpGet(url: String, userAgent: String = UA): String {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 15_000
        setRequestProperty("User-Agent", userAgent)
        setRequestProperty("Accept-Language", "pt-BR,pt;q=0.9")
    }
    try {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) error("HTTP $code em ${URL(url).host}")
        return body
    } finally {
        conn.disconnect()
    }
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

/* ---------------- Clima ---------------- */

data class Weather(
    val tempC: Int,
    val code: Int,
    val isDay: Boolean,
    val maxC: Int,
    val minC: Int,
    val city: String?,
) {
    val description: String get() = weatherText(code)
    val kind: WeatherKind get() = weatherKind(code)
}

enum class WeatherKind { Clear, Cloudy, Fog, Rain, Storm, Snow }

fun fetchWeather(lat: Double, lon: Double): Weather {
    val json = JSONObject(
        httpGet(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,weather_code,is_day" +
                "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1"
        )
    )
    val cur = json.getJSONObject("current")
    val daily = json.getJSONObject("daily")
    return Weather(
        tempC = Math.round(cur.getDouble("temperature_2m")).toInt(),
        code = cur.getInt("weather_code"),
        isDay = cur.optInt("is_day", 1) == 1,
        maxC = Math.round(daily.getJSONArray("temperature_2m_max").getDouble(0)).toInt(),
        minC = Math.round(daily.getJSONArray("temperature_2m_min").getDouble(0)).toInt(),
        city = runCatching { reverseCity(lat, lon) }.getOrNull(),
    )
}

/** Nome da cidade (ou bairro) para a posição atual. */
fun reverseCity(lat: Double, lon: Double): String? {
    val f = JSONObject(httpGet("https://photon.komoot.io/reverse?lat=$lat&lon=$lon"))
        .getJSONArray("features")
    if (f.length() == 0) return null
    val p = f.getJSONObject(0).getJSONObject("properties")
    return listOf("city", "town", "village", "county", "district").firstNotNullOfOrNull { k ->
        p.optString(k).takeIf { it.isNotBlank() }
    }
}

/** Códigos WMO usados pelo Open-Meteo. */
fun weatherText(code: Int): String = when (code) {
    0 -> "Céu limpo"
    1 -> "Poucas nuvens"
    2 -> "Parcialmente nublado"
    3 -> "Nublado"
    45, 48 -> "Neblina"
    51, 53, 55, 56, 57 -> "Garoa"
    61, 63, 66, 80, 81 -> "Chuva"
    65, 67, 82 -> "Chuva forte"
    71, 73, 75, 77, 85, 86 -> "Neve"
    95, 96, 99 -> "Tempestade"
    else -> "Tempo instável"
}

fun weatherKind(code: Int): WeatherKind = when (code) {
    0, 1 -> WeatherKind.Clear
    2, 3 -> WeatherKind.Cloudy
    45, 48 -> WeatherKind.Fog
    95, 96, 99 -> WeatherKind.Storm
    71, 73, 75, 77, 85, 86 -> WeatherKind.Snow
    in 51..82 -> WeatherKind.Rain
    else -> WeatherKind.Cloudy
}

/** Previsão completa para a tela de clima. */
data class Forecast(
    val now: Weather,
    val feelsC: Int,
    val humidity: Int,
    val windKmh: Int,
    val windDir: Int,
    val gustKmh: Int,
    val pressure: Int,
    val uv: Double,
    val visibilityKm: Double,
    val clouds: Int,
    val sunrise: String,
    val sunset: String,
    val hours: List<HourForecast>,
    val days: List<DayForecast>,
    val air: AirQuality?,
)

data class HourForecast(val hour: String, val tempC: Int, val rainPct: Int, val code: Int, val isDay: Boolean)
data class DayForecast(val date: String, val code: Int, val maxC: Int, val minC: Int, val rainPct: Int, val rainMm: Double, val uvMax: Double, val windMax: Int)
data class AirQuality(val usAqi: Int, val pm25: Double, val pm10: Double, val ozone: Double, val no2: Double) {
    val label: String get() = when {
        usAqi <= 50 -> "Boa"
        usAqi <= 100 -> "Moderada"
        usAqi <= 150 -> "Ruim para sensíveis"
        usAqi <= 200 -> "Ruim"
        usAqi <= 300 -> "Muito ruim"
        else -> "Perigosa"
    }
}

fun uvLabel(uv: Double): String = when {
    uv < 3 -> "Baixo"
    uv < 6 -> "Moderado"
    uv < 8 -> "Alto"
    uv < 11 -> "Muito alto"
    else -> "Extremo"
}

fun windDirection(deg: Int): String =
    listOf("N", "NE", "L", "SE", "S", "SO", "O", "NO")[(((deg % 360) + 22.5) / 45).toInt() % 8]

fun fetchForecast(lat: Double, lon: Double, city: String?): Forecast {
    val j = JSONObject(
        httpGet(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,is_day,wind_speed_10m," +
                "wind_direction_10m,wind_gusts_10m,pressure_msl,uv_index,visibility,cloud_cover" +
                "&hourly=temperature_2m,precipitation_probability,weather_code,is_day&forecast_hours=24" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max," +
                "precipitation_sum,uv_index_max,sunrise,sunset,wind_speed_10m_max&forecast_days=7&timezone=auto"
        )
    )
    val c = j.getJSONObject("current")
    val h = j.getJSONObject("hourly")
    val d = j.getJSONObject("daily")
    fun r(x: Double) = Math.round(x).toInt()
    val hours = (0 until h.getJSONArray("time").length()).map { i ->
        HourForecast(
            hour = h.getJSONArray("time").getString(i).takeLast(5),
            tempC = r(h.getJSONArray("temperature_2m").getDouble(i)),
            rainPct = h.getJSONArray("precipitation_probability").optInt(i, 0),
            code = h.getJSONArray("weather_code").getInt(i),
            isDay = h.getJSONArray("is_day").optInt(i, 1) == 1,
        )
    }
    val days = (0 until d.getJSONArray("time").length()).map { i ->
        DayForecast(
            date = d.getJSONArray("time").getString(i),
            code = d.getJSONArray("weather_code").getInt(i),
            maxC = r(d.getJSONArray("temperature_2m_max").getDouble(i)),
            minC = r(d.getJSONArray("temperature_2m_min").getDouble(i)),
            rainPct = d.getJSONArray("precipitation_probability_max").optInt(i, 0),
            rainMm = d.getJSONArray("precipitation_sum").optDouble(i, 0.0),
            uvMax = d.getJSONArray("uv_index_max").optDouble(i, 0.0),
            windMax = r(d.getJSONArray("wind_speed_10m_max").optDouble(i, 0.0)),
        )
    }
    val air = runCatching {
        val a = JSONObject(
            httpGet(
                "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$lat&longitude=$lon" +
                    "&current=us_aqi,pm10,pm2_5,ozone,nitrogen_dioxide&timezone=auto"
            )
        ).getJSONObject("current")
        AirQuality(a.optInt("us_aqi"), a.optDouble("pm2_5"), a.optDouble("pm10"), a.optDouble("ozone"), a.optDouble("nitrogen_dioxide"))
    }.getOrNull()
    return Forecast(
        now = Weather(r(c.getDouble("temperature_2m")), c.getInt("weather_code"), c.optInt("is_day", 1) == 1, days[0].maxC, days[0].minC, city),
        feelsC = r(c.getDouble("apparent_temperature")),
        humidity = c.optInt("relative_humidity_2m"),
        windKmh = r(c.optDouble("wind_speed_10m")),
        windDir = c.optInt("wind_direction_10m"),
        gustKmh = r(c.optDouble("wind_gusts_10m")),
        pressure = r(c.optDouble("pressure_msl")),
        uv = c.optDouble("uv_index", 0.0),
        visibilityKm = c.optDouble("visibility", 0.0) / 1000,
        clouds = c.optInt("cloud_cover"),
        sunrise = d.getJSONArray("sunrise").getString(0).takeLast(5),
        sunset = d.getJSONArray("sunset").getString(0).takeLast(5),
        hours = hours,
        days = days,
        air = air,
    )
}

/* ---------------- Cotações ---------------- */

data class Quote(val price: Double, val previousClose: Double, val series: List<Double>) {
    val changePct: Double get() = if (previousClose == 0.0) 0.0 else (price - previousClose) / previousClose * 100
}

/** symbol: "^BVSP" para o Ibovespa, "BRL=X" para o dólar em reais. */
fun fetchQuote(symbol: String): Quote {
    // o Yahoo recusa pedidos sem um User-Agent de navegador
    val json = JSONObject(
        httpGet(
            "https://query1.finance.yahoo.com/v8/finance/chart/${enc(symbol)}?range=1d&interval=15m",
            userAgent = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36",
        )
    )
    val r = json.getJSONObject("chart").getJSONArray("result").getJSONObject(0)
    val meta = r.getJSONObject("meta")
    val closes = r.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0)?.optJSONArray("close")
    val series = buildList {
        if (closes != null) for (i in 0 until closes.length()) if (!closes.isNull(i)) add(closes.getDouble(i))
    }
    val price = meta.getDouble("regularMarketPrice")
    val prev = meta.optDouble("chartPreviousClose", meta.optDouble("previousClose", price))
    return Quote(price, prev, series.ifEmpty { listOf(prev, price) })
}

/* ---------------- Notícias ---------------- */

data class NewsItem(val title: String, val summary: String)

fun fetchNews(): List<String> = fetchNewsItems().map { it.title }

/** Manchetes do g1 com um resumo curto (para a assistente contar as notícias). */
fun fetchNewsItems(): List<NewsItem> {
    val xml = httpGet("https://g1.globo.com/rss/g1/")
    val parser = Xml.newPullParser().apply { setInput(StringReader(xml)) }
    val items = mutableListOf<NewsItem>()
    var inItem = false
    var title = ""
    var summary = ""
    while (parser.next() != XmlPullParser.END_DOCUMENT && items.size < 15) {
        when (parser.eventType) {
            XmlPullParser.START_TAG -> if (inItem) when (parser.name) {
                "title" -> title = parser.nextText().trim()
                "description" -> summary = parser.nextText()
                    .replace(Regex("<[^>]+>"), " ").replace(Regex("&[a-z#0-9]+;"), " ")
                    .replace(Regex("\\s+"), " ").trim().take(260)
            } else if (parser.name == "item") { inItem = true; title = ""; summary = "" }
            XmlPullParser.END_TAG -> if (parser.name == "item") {
                inItem = false
                if (title.isNotEmpty()) items += NewsItem(title, summary)
            }
        }
    }
    return items
}

/* ---------------- Endereços e rotas ---------------- */

data class Place(val name: String, val lat: Double, val lon: Double, val detail: String = "")

/** Procura um lugar pelo nome, priorizando resultados perto da posição atual. */
fun geocode(query: String, nearLat: Double?, nearLon: Double?): Place? =
    searchPlaces(query, nearLat, nearLon, limit = 1).firstOrNull()

/**
 * Busca lugares em anéis: primeiro ~15 km em volta, depois a região, depois o país todo.
 * Assim "cinema" acha o cinema da sua cidade, e não o mais famoso de São Paulo.
 */
fun searchPlaces(query: String, nearLat: Double?, nearLon: Double?, limit: Int = 6): List<Place> {
    val found = LinkedHashMap<String, Place>()
    val rings = if (nearLat != null && nearLon != null) listOf(0.15, 0.6, null) else listOf(null)
    for (r in rings) {
        var url = "https://photon.komoot.io/api/?q=${enc(query)}&limit=$limit"
        if (nearLat != null && nearLon != null) {
            url += "&lat=$nearLat&lon=$nearLon"
            if (r != null) url += "&bbox=${nearLon - r},${nearLat - r},${nearLon + r},${nearLat + r}"
        }
        val f = runCatching { JSONObject(httpGet(url)).getJSONArray("features") }.getOrNull() ?: continue
        for (i in 0 until f.length()) {
            val place = parsePlace(f.getJSONObject(i), query) ?: continue
            found.putIfAbsent("${place.name}|${"%.3f".format(java.util.Locale.ROOT, place.lat)}", place)
        }
        if (found.size >= limit) break
    }
    return found.values.take(limit)
}

private fun parsePlace(feat: JSONObject, query: String): Place? {
    val c = feat.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return null
    val p = feat.getJSONObject("properties")
    fun prop(k: String) = p.optString(k).takeIf { it.isNotBlank() && it != "*" }
    val street = prop("street")
    val number = prop("housenumber")
    val name = prop("name") ?: listOfNotNull(street, number).joinToString(", ").ifBlank { query }
    val detail = listOfNotNull(
        listOfNotNull(street, number).joinToString(", ").takeIf { it.isNotBlank() && it != name },
        prop("district"),
        prop("city") ?: prop("town") ?: prop("county"),
    ).joinToString(" · ")
    return Place(name, c.getDouble(1), c.getDouble(0), detail)
}

data class NavStep(
    val type: String,
    val modifier: String?,
    val exit: Int?,
    val street: String,
    val lat: Double,
    val lon: Double,
    val distanceM: Double,
)

data class NavRoute(
    val dest: String,
    val destLat: Double,
    val destLon: Double,
    val distanceM: Double,
    val durationS: Double,
    /** pontos (lat, lon) do traçado */
    val points: List<Pair<Double, Double>>,
    val steps: List<NavStep>,
)

fun fetchRoute(fromLat: Double, fromLon: Double, to: Place): NavRoute {
    val json = JSONObject(
        httpGet(
            "https://router.project-osrm.org/route/v1/driving/$fromLon,$fromLat;${to.lon},${to.lat}" +
                "?overview=full&geometries=geojson&steps=true"
        )
    )
    if (json.optString("code") != "Ok") error("Sem rota: ${json.optString("message")}")
    val route = json.getJSONArray("routes").getJSONObject(0)
    val coords: JSONArray = route.getJSONObject("geometry").getJSONArray("coordinates")
    val points = (0 until coords.length()).map { i ->
        val c = coords.getJSONArray(i); c.getDouble(1) to c.getDouble(0)
    }
    val stepsJson = route.getJSONArray("legs").getJSONObject(0).getJSONArray("steps")
    val steps = (0 until stepsJson.length()).map { i ->
        val s = stepsJson.getJSONObject(i)
        val m = s.getJSONObject("maneuver")
        val loc = m.getJSONArray("location")
        NavStep(
            type = m.optString("type"),
            modifier = m.optString("modifier").takeIf { it.isNotBlank() },
            exit = if (m.has("exit")) m.getInt("exit") else null,
            street = s.optString("name"),
            lat = loc.getDouble(1),
            lon = loc.getDouble(0),
            distanceM = s.optDouble("distance", 0.0),
        )
    }
    return NavRoute(to.name, to.lat, to.lon, route.getDouble("distance"), route.getDouble("duration"), points, steps)
}

/** Instrução falada/escrita para uma manobra do OSRM. */
fun instruction(step: NavStep): String {
    val on = if (step.street.isNotBlank()) " na ${step.street}" else ""
    val turn = when (step.modifier) {
        "left" -> "Vire à esquerda"
        "right" -> "Vire à direita"
        "slight left" -> "Mantenha-se à esquerda"
        "slight right" -> "Mantenha-se à direita"
        "sharp left" -> "Vire acentuadamente à esquerda"
        "sharp right" -> "Vire acentuadamente à direita"
        "uturn" -> "Faça o retorno"
        else -> "Siga em frente"
    }
    return when (step.type) {
        "depart" -> "Siga" + (if (step.street.isNotBlank()) " pela ${step.street}" else " em frente")
        "arrive" -> "Você chegou ao destino"
        "roundabout", "rotary" -> "Na rotatória, pegue a ${step.exit ?: 1}ª saída" + on
        "fork" -> (if (step.modifier?.contains("left") == true) "Na bifurcação, fique à esquerda" else "Na bifurcação, fique à direita") + on
        "merge" -> "Entre" + on
        "on ramp" -> "Pegue o acesso" + on
        "off ramp" -> "Pegue a saída" + on
        else -> turn + on
    }
}

/** Distância em metros entre dois pontos. */
fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * r * atan2(sqrt(a), sqrt(1 - a))
}
