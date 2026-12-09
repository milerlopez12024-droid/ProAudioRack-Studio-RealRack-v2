package com.jesuscazares.proaudiorack.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jesuscazares.proaudiorack.audio.RackStore
import com.jesuscazares.proaudiorack.dsp.BeatClock
import com.jesuscazares.proaudiorack.dsp.Mod
import com.jesuscazares.proaudiorack.dsp.Telemetry
import kotlin.math.max

/** Placa pequeña con tira de LEDs que la rodea y destello blanco al ritmo. */
@Composable
private fun NeonName() {
    val frame = LocalFrame.current
    Box(Modifier.size(width = 148.dp, height = 28.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val time = frame.value
            val flash = if (time >= 0) BeatClock.flash() else 0f
            val corner = CornerRadius(7.dp.toPx())
            // Halo blanco desde atrás.
            for (k in 6 downTo 1) {
                val grow = k * 1.8.dp.toPx()
                drawRoundRect(
                    Color.White.copy(alpha = flash * 0.11f * (7 - k) / 6f),
                    Offset(-grow, -grow), Size(size.width + grow * 2, size.height + grow * 2),
                    CornerRadius(corner.x + grow)
                )
            }
            drawRoundRect(Color(0xFF08080C), size = size, cornerRadius = corner)
            drawRoundRect(Color.White.copy(alpha = 0.18f + flash * 0.5f), size = size, cornerRadius = corner, style = Stroke(1.dp.toPx()))
            // LEDs que recorren el contorno.
            val w = size.width
            val h = size.height
            val perimeter = 2 * (w + h)
            val head = (time % 2_000_000_000L) / 2_000_000_000f
            val leds = 44
            for (i in 0 until leds) {
                val d = perimeter * i / leds
                val point = when {
                    d < w -> Offset(d, 0f)
                    d < w + h -> Offset(w, d - w)
                    d < 2 * w + h -> Offset(w - (d - w - h), h)
                    else -> Offset(0f, h - (d - 2 * w - h))
                }
                val distance = ((head - i.toFloat() / leds) + 1f) % 1f
                val trail = max(0f, 1f - distance * 3f)
                val color = RAINBOW[i * RAINBOW.size / leds]
                drawCircle(color.copy(alpha = 0.22f + trail * 0.78f), (1.2f + trail).dp.toPx(), point)
            }
        }
        Label("BY. JESÚS CAZARES.", color = Color.White, size = 9.5.sp, glow = true, align = TextAlign.Center)
    }
}

/** Nombre, módulo de energía (1-9 = módulos, M = maestro) y selector de página. */
@Composable
fun Header() {
    val p = RackStore.params
    val skin = LocalSkin.current
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp)) {
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Label("PRO AUDIO RACK", color = Color.White, size = 15.sp)
                Readout(size = 9.sp) { "FLOAT32 DSP • ${"%.1f".format(Telemetry.sampleRate / 1000f)} kHz" }
            }
            NeonName()
            Gap(4.dp)
        }
    }
    RackUnit(title = "POWER CONTROL", subtitle = "1-9 MÓDULOS • M MAESTRO DSP", lit = p.master) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (i in 0 until Mod.COUNT) {
                Rocker("${i + 1}", p.power[i]) {
                    RackStore.update { s -> s.copy(power = s.power.mapIndexed { k, v -> if (k == i) !v else v }) }
                }
            }
            Rocker("M", p.master) { RackStore.update { it.copy(master = !it.master) } }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            HwButton("LADO 1 • PROCESADO DSP", RackStore.page == 0, Modifier.weight(1f), textSize = 9.sp) { RackStore.page = 0 }
            Gap()
            HwButton("LADO 2 • CONTROLES", RackStore.page == 1, Modifier.weight(1f), color = CRIMSON.accent, textSize = 9.sp) {
                RackStore.page = 1
            }
        }
        if (RackStore.page == 0) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                SKINS.take(3).forEachIndexed { i, s ->
                    if (i > 0) Gap(4.dp)
                    HwButton(s.name, RackStore.skin == i, Modifier.weight(1f), color = skin.accent, textSize = 7.5.sp) { RackStore.skin = i }
                }
            }
        }
    }
}
