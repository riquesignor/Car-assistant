package com.example.carinterface.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Texto com a cor do painel por padrão. */
@Composable
fun T(
    text: String,
    size: TextUnit = 14.sp,
    color: Color = LocalPalette.current.text,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = size,
        fontWeight = weight,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        lineHeight = size * 1.25f,
    )
}

/** Botão redondo só com ícone. */
@Composable
fun RoundIcon(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    size: Dp = 38.dp,
    iconSize: Dp = 19.dp,
    bg: Color = LocalPalette.current.surface,
    fg: Color = LocalPalette.current.text,
    border: Color? = LocalPalette.current.line,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .then(if (border != null) Modifier.border(1.dp, border, CircleShape) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(iconSize))
    }
}

/** Botão em forma de pílula, usado para destinos e sugestões. */
@Composable
fun Chip(text: String, onClick: () -> Unit, hint: String? = null) {
    val p = LocalPalette.current
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(p.surface2)
            .border(1.dp, p.line, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        T(text, 14.sp, weight = FontWeight.Medium, maxLines = 1)
        if (hint != null) T(hint, 13.sp, p.muted, maxLines = 1)
    }
}

/** Barra fina de progresso. */
@Composable
fun ProgressLine(fraction: Float, track: Color, fill: Color, modifier: Modifier = Modifier) {
    Box(modifier.height(4.dp).clip(RoundedCornerShape(4.dp)).background(track)) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .clip(RoundedCornerShape(4.dp))
                .background(fill)
        )
    }
}

/** Controles de música: anterior, tocar/pausar, próxima. */
@Composable
fun Transport(state: CarState, fg: Color, mainBg: Color, mainFg: Color) {
    val actions = LocalActions.current
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(CarIcons.Prev, "Faixa anterior", { actions.previous() }, 40.dp, 20.dp, Color.Transparent, fg, null)
        RoundIcon(
            if (state.playing) CarIcons.Pause else CarIcons.Play,
            "Pausar ou tocar",
            { actions.playPause() },
            46.dp, 20.dp, mainBg, mainFg, null,
        )
        RoundIcon(CarIcons.Next, "Próxima faixa", { actions.next() }, 40.dp, 20.dp, Color.Transparent, fg, null)
    }
}
