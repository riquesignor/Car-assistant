package com.example.carinterface.ui.car

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Cores do painel. Mesmos valores da demo em HTML (design/demo/style.css). */
@Immutable
data class CarPalette(
    val bg: Color,
    val rail: Color,
    val surface: Color,
    val surface2: Color,
    val line: Color,
    val text: Color,
    val muted: Color,
    val needle: Color,
    val needleInk: Color,
    val sky: Color,
    val up: Color,
    val down: Color,
    val sun: Color,
    val glass: Color,
    val mapLand: Color,
    val mapBlock: Color,
    val mapRoad: Color,
    val mapRoadEdge: Color,
    val mapMajor: Color,
    val mapMajorEdge: Color,
    val mapWater: Color,
    val mapPark: Color,
    val mapLabel: Color,
)

val NightPalette = CarPalette(
    bg = Color(0xFF0F1A33),
    rail = Color(0xFF13213F),
    surface = Color(0xFF1A2A4D),
    surface2 = Color(0xFF233660),
    line = Color(0x24A9C7FF),
    text = Color(0xFFEEF2FF),
    muted = Color(0xFF93A3C8),
    needle = Color(0xFFFF6B3D),
    needleInk = Color(0xFF1A0B05),
    sky = Color(0xFF8FB8FF),
    up = Color(0xFF5BD6A0),
    down = Color(0xFFFF7A8A),
    sun = Color(0xFFFFC15A),
    glass = Color(0xEB1A2A4D),
    mapLand = Color(0xFF16264A),
    mapBlock = Color(0xFF1C2F59),
    mapRoad = Color(0xFF24386A),
    mapRoadEdge = Color(0xFF13234A),
    mapMajor = Color(0xFF3A5285),
    mapMajorEdge = Color(0xFF142650),
    mapWater = Color(0xFF1D4B7C),
    mapPark = Color(0xFF1F4A4A),
    mapLabel = Color(0xFF8FA3CF),
)

val DayPalette = CarPalette(
    bg = Color(0xFFE6ECF7),
    rail = Color(0xFFD9E2F2),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFEEF2FA),
    line = Color(0x1A101C3A),
    text = Color(0xFF101C3A),
    muted = Color(0xFF56658A),
    needle = Color(0xFFEE5522),
    needleInk = Color(0xFFFFFFFF),
    sky = Color(0xFF2F6FE0),
    up = Color(0xFF128A5A),
    down = Color(0xFFD23A4E),
    sun = Color(0xFFE59A14),
    glass = Color(0xF0FFFFFF),
    mapLand = Color(0xFFEEF2F8),
    mapBlock = Color(0xFFE0E7F2),
    mapRoad = Color(0xFFFFFFFF),
    mapRoadEdge = Color(0xFFD3DCEA),
    mapMajor = Color(0xFFFFFFFF),
    mapMajorEdge = Color(0xFFC4D0E4),
    mapWater = Color(0xFFBCD8F5),
    mapPark = Color(0xFFCDEBD8),
    mapLabel = Color(0xFF6A7898),
)

val LocalPalette = staticCompositionLocalOf { NightPalette }
