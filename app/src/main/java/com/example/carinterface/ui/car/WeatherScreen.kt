package com.example.carinterface.ui.car

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.carinterface.data.DayForecast
import com.example.carinterface.data.Forecast
import com.example.carinterface.data.Weather
import com.example.carinterface.data.uvLabel
import com.example.carinterface.data.weatherText
import com.example.carinterface.data.windDirection
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val shape = RoundedCornerShape(22.dp)
private val ptBR: Locale = Locale.forLanguageTag("pt-BR")

/** Tela só de clima: agora, próximas horas, próximos dias e qualidade do ar (Open-Meteo, sem chave). */
@Composable
fun WeatherScreen(state: CarState) {
    val p = LocalPalette.current
    val f = state.forecast
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(CarIcons.Back, "Voltar", { state.screen = Screen.Home })
            Spacer(Modifier.width(12.dp))
            T("Clima" + (f?.now?.city ?: state.weather?.city)?.let { " em $it" }.orEmpty(), 22.sp, weight = FontWeight.Medium, maxLines = 1,
                modifier = Modifier.weight(1f))
            if (state.forecastLoading) T("Atualizando…", 13.sp, p.muted)
        }
        Spacer(Modifier.height(8.dp))
        if (f == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                T(
                    when {
                        state.forecastLoading -> "Carregando a previsão…"
                        !state.hasFix -> "A previsão precisa da localização."
                        else -> "Sem previsão agora. Verifique a internet."
                    },
                    17.sp, p.muted,
                )
            }
            return
        }
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NowPanel(f, Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.weight(1.35f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HoursPanel(f, Modifier.fillMaxWidth())
                DaysPanel(f.days, Modifier.fillMaxWidth().weight(1f))
            }
        }
    }
}

@Composable
private fun NowPanel(f: Forecast, modifier: Modifier) {
    val p = LocalPalette.current
    Column(
        modifier.clip(shape).background(p.surface).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("${f.now.tempC}°", 52.sp, weight = FontWeight.Medium)
                T(f.now.description, 16.sp, maxLines = 1)
                T("Sensação de ${f.feelsC}° · máx ${f.now.maxC}° mín ${f.now.minC}°", 13.sp, p.muted, maxLines = 2)
            }
            WeatherGlyph(f.now, Modifier.size(84.dp))
        }
        val air = f.air
        val rows = listOfNotNull(
            "Umidade" to "${f.humidity}%",
            "Vento" to "${f.windKmh} km/h ${windDirection(f.windDir)}",
            "Rajadas" to "${f.gustKmh} km/h",
            "Índice UV" to "%.1f · %s".format(ptBR, f.uv, uvLabel(f.uv)),
            "Pressão" to "${f.pressure} hPa",
            "Visibilidade" to "%.0f km".format(ptBR, f.visibilityKm),
            "Nuvens" to "${f.clouds}%",
            "Nascer do sol" to f.sunrise,
            "Pôr do sol" to f.sunset,
            air?.let { "Qualidade do ar" to "${it.usAqi} · ${it.label}" },
            air?.let { "PM2,5 / PM10" to "%.0f / %.0f µg/m³".format(ptBR, it.pm25, it.pm10) },
            air?.let { "Ozônio / NO₂" to "%.0f / %.0f µg/m³".format(ptBR, it.ozone, it.no2) },
        )
        rows.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (k, v) -> Stat(k, v, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    val p = LocalPalette.current
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(p.surface2).padding(horizontal = 12.dp, vertical = 8.dp)) {
        T(label, 12.sp, p.muted, maxLines = 1)
        T(value, 15.sp, weight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun HoursPanel(f: Forecast, modifier: Modifier) {
    val p = LocalPalette.current
    Column(modifier.clip(shape).background(p.surface).padding(vertical = 12.dp)) {
        T("Próximas 24 horas", 14.sp, p.muted, modifier = Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
            f.hours.forEachIndexed { i, h ->
                Column(Modifier.width(58.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    T(if (i == 0) "Agora" else h.hour, 12.sp, p.muted)
                    WeatherGlyph(Weather(h.tempC, h.code, h.isDay, 0, 0, null), Modifier.size(34.dp))
                    T("${h.tempC}°", 16.sp, weight = FontWeight.Medium)
                    T(if (h.rainPct > 0) "${h.rainPct}%" else " ", 12.sp, p.sky)
                }
            }
        }
    }
}

@Composable
private fun DaysPanel(days: List<DayForecast>, modifier: Modifier) {
    val p = LocalPalette.current
    val lo = days.minOfOrNull { it.minC } ?: 0
    val hi = (days.maxOfOrNull { it.maxC } ?: 1).coerceAtLeast(lo + 1)
    Column(
        modifier.clip(shape).background(p.surface).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        days.forEachIndexed { i, d ->
            Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                T(dayName(d.date, i), 15.sp, weight = FontWeight.Medium, modifier = Modifier.width(64.dp), maxLines = 1)
                WeatherGlyph(Weather(d.maxC, d.code, true, d.maxC, d.minC, null), Modifier.size(28.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.width(96.dp)) {
                    T(weatherText(d.code), 12.sp, p.muted, maxLines = 1)
                    T(
                        listOfNotNull(
                            if (d.rainPct > 0) "${d.rainPct}% chuva" else null,
                            "UV %.0f".format(ptBR, d.uvMax),
                        ).joinToString(" · "),
                        11.sp, p.sky, maxLines = 1,
                    )
                }
                T("${d.minC}°", 14.sp, p.muted, modifier = Modifier.width(34.dp))
                // barra da faixa de temperatura do dia, na escala da semana
                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(p.surface2)) {
                    val start = (d.minC - lo).toFloat() / (hi - lo)
                    val end = (d.maxC - lo).toFloat() / (hi - lo)
                    Row(Modifier.fillMaxSize()) {
                        if (start > 0f) Spacer(Modifier.weight(start))
                        Box(
                            Modifier.weight((end - start).coerceAtLeast(0.05f)).fillMaxHeight().clip(RoundedCornerShape(3.dp))
                                .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(p.sky, p.sun)))
                        )
                        if (end < 1f) Spacer(Modifier.weight(1f - end))
                    }
                }
                T("${d.maxC}°", 14.sp, weight = FontWeight.Medium, modifier = Modifier.padding(start = 8.dp).width(34.dp))
                T("${d.windMax} km/h", 11.sp, p.muted, modifier = Modifier.width(56.dp), maxLines = 1)
            }
        }
    }
}

private fun dayName(date: String, index: Int): String = when (index) {
    0 -> "Hoje"
    1 -> "Amanhã"
    else -> runCatching {
        val d = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(date)!!
        val c = Calendar.getInstance().apply { time = d }
        SimpleDateFormat("EEE d", ptBR).format(c.time).replace(".", "").replaceFirstChar { it.uppercase() }
    }.getOrDefault(date)
}
