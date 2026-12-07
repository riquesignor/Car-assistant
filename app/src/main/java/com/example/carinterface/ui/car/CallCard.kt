package com.example.carinterface.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val green = Color(0xFF2FBF71)
private val red = Color(0xFFE5484D)

/** Ligação tocando ou em andamento: nome, tempo e botões grandes de atender e desligar. */
@Composable
fun CallCard(state: CarState, compact: Boolean = false) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    val call = state.call ?: return
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(call) { while (true) { now = System.currentTimeMillis(); delay(1000) } }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.glass)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(if (call.ringing) green else p.surface2), contentAlignment = Alignment.Center) {
                Icon(CarIcons.Phone, null, tint = if (call.ringing) Color.White else p.text, modifier = Modifier.size(19.dp))
            }
            Column(Modifier.weight(1f)) {
                T(call.name ?: "Número desconhecido", if (compact) 15.sp else 17.sp, weight = FontWeight.Medium, maxLines = 1)
                T(if (call.ringing) "Chamada recebida" else "Em ligação · ${formatMs(now - call.since)}", 12.5.sp, p.muted, maxLines = 1)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (call.ringing) CallButton("Atender", green, Modifier.weight(1f)) { actions.answerCall() }
            CallButton(if (call.ringing) "Recusar" else "Desligar", red, Modifier.weight(1f)) { actions.endCall() }
        }
    }
}

@Composable
private fun CallButton(label: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(42.dp).clip(RoundedCornerShape(14.dp)).background(color).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { T(label, 15.sp, Color.White, FontWeight.Medium) }
}
