package com.example.carinterface.ui.car

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/* ---------------- Vídeo ---------------- */

@Composable
fun MediaScreen(state: CarState) {
    val p = LocalPalette.current
    var tab by remember { mutableStateOf("YouTube") }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("YouTube", "Netflix").forEach { name ->
                val on = tab == name
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(if (on) p.text else p.surface2)
                        .clickable { tab = name }.padding(horizontal = 18.dp, vertical = 9.dp)
                ) { T(name, 14.sp, if (on) p.bg else p.text, FontWeight.Medium) }
            }
            Spacer(Modifier.weight(1f))
            T(if (state.moving) "Carro em movimento" else "Carro parado", 13.sp, if (state.moving) p.needle else p.up)
        }
        Box(
            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(26.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF2B3E6B), Color(0xFF8A3B2E), Color(0xFF1A1F2E))))
        ) {
            Column(Modifier.align(Alignment.BottomStart).padding(22.dp)) {
                T(if (tab == "YouTube") "Estrada da Serra ao amanhecer" else "Série: Rota 66", 22.sp, Color.White, FontWeight.Medium)
                T(if (tab == "YouTube") "Canal Viagens, 12 min" else "Temporada 1, episódio 3", 14.sp, Color.White.copy(alpha = .75f))
            }
            if (!state.moving) {
                Box(Modifier.align(Alignment.Center).size(76.dp).clip(CircleShape).background(Color.White.copy(alpha = .92f)), contentAlignment = Alignment.Center) {
                    Icon(CarIcons.Play, "Assistir", tint = Color(0xFF0F1A33), modifier = Modifier.size(34.dp))
                }
            } else {
                Box(Modifier.fillMaxSize().background(Color(0xE60F1A33)), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(64.dp).clip(CircleShape).background(p.needle), contentAlignment = Alignment.Center) {
                            Icon(CarIcons.Lock, null, tint = p.needleInk, modifier = Modifier.size(30.dp))
                        }
                        T("Vídeo pausado enquanto o carro anda", 20.sp, Color.White, FontWeight.Medium)
                        T("Ele volta sozinho quando você parar.", 14.sp, Color.White.copy(alpha = .75f))
                    }
                }
            }
        }
    }
}

/* ---------------- Ajustes ---------------- */

private val fieldKeys = listOf(
    Triple("name", "Seu nome", false),
    Triple("gemini", "Chave do Gemini", true),
    Triple("nvidia", "Chave da NVIDIA", true),
    Triple("mistral", "Chave da Mistral", true),
    Triple("spotify", "Spotify Client ID", true),
    Triple("maps", "Chave do Google Maps", true),
)

@Composable
fun SettingsScreen(state: CarState, prefs: SharedPreferences) {
    val p = LocalPalette.current
    val values = remember { fieldKeys.associate { it.first to mutableStateOf(prefs.getString(it.first, "") ?: "") } }

    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)).background(p.surface).verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        T("Ajustes", 24.sp, weight = FontWeight.Medium)
        fieldKeys.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                pair.forEach { (key, label, secret) ->
                    Field(label, values.getValue(key).value, secret, Modifier.weight(1f)) { values.getValue(key).value = it }
                }
            }
        }

        T("Velocidade simulada (até o GPS entrar)", 15.sp, weight = FontWeight.Medium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip("Parado", { state.speed = 0f })
            Chip("Cidade", { state.speed = 40f })
            Chip("Estrada", { state.speed = 100f })
            Spacer(Modifier.weight(1f))
            T("${state.speed.roundToInt()} km/h", 16.sp, if (state.moving) p.needle else p.up, FontWeight.Medium)
        }
        Slider(
            value = state.speed, onValueChange = { state.speed = it }, valueRange = 0f..MAX_SPEED,
            colors = SliderDefaults.colors(thumbColor = p.needle, activeTrackColor = p.needle, inactiveTrackColor = p.surface2),
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            T("Modo noite", 15.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Chip(if (state.night) "Ligado" else "Desligado", { state.night = !state.night })
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.align(Alignment.End)) {
            Box(
                Modifier.clip(RoundedCornerShape(14.dp)).background(p.surface2).clickable {
                    fieldKeys.forEach { values.getValue(it.first).value = prefs.getString(it.first, "") ?: "" }
                }.padding(horizontal = 18.dp, vertical = 12.dp)
            ) { T("Descartar", 14.sp, weight = FontWeight.Medium) }
            Box(
                Modifier.clip(RoundedCornerShape(14.dp)).background(p.needle).clickable {
                    prefs.edit().apply { values.forEach { (k, v) -> putString(k, v.value.trim()) } }.apply()
                    state.userName = values.getValue("name").value.trim()
                    state.showToast("Ajustes salvos")
                }.padding(horizontal = 18.dp, vertical = 12.dp)
            ) { T("Salvar ajustes", 14.sp, p.needleInk, FontWeight.Medium) }
        }
    }
}

@Composable
private fun Field(label: String, value: String, secret: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
    val p = LocalPalette.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        T(label, 13.sp, p.muted)
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = TextStyle(color = p.text, fontSize = 15.sp),
            cursorBrush = SolidColor(p.needle),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(p.surface2)
                .border(1.dp, p.line, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 13.dp),
        )
    }
}
