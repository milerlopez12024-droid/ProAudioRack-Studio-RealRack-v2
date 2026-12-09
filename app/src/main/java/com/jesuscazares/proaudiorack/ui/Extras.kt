package com.jesuscazares.proaudiorack.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jesuscazares.proaudiorack.audio.RackStore
import com.jesuscazares.proaudiorack.dsp.BeatClock
import com.jesuscazares.proaudiorack.dsp.Mod
import com.jesuscazares.proaudiorack.dsp.RackParams
import com.jesuscazares.proaudiorack.dsp.Telemetry
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private fun change(block: (RackParams) -> RackParams) = RackStore.update(block)

// ───────── Generador subarmónico ─────────
@Composable
fun SubGenUnit() {
    val p = RackStore.params
    val skin = LocalSkin.current
    fun pct(v: Float) = "${(v * 100).roundToInt()} %"
    RackUnit(
        "AI SUB-HARMONIC GENERATOR",
        "3 BANDAS • COMPRESOR AUTOMÁTICO",
        p.on(Mod.SUBGEN),
        {
            HwButton(if (p.power[Mod.SUBGEN]) "ACTIVE" else "BYPASS", p.power[Mod.SUBGEN]) {
                change { s -> s.copy(power = s.power.mapIndexed { k, v -> if (k == Mod.SUBGEN) !v else v }) }
            }
        }
    ) {
        Screen(62.dp, Modifier.fillMaxWidth()) {
            val row = size.height / 3
            for (i in 0..2) {
                val level = meterPosition(Telemetry.subBands[i])
                drawRect(skin.glow.copy(alpha = 0.15f), Offset(0f, i * row + 2f), Size(size.width, row - 4f))
                drawRect(skin.glow, Offset(0f, i * row + 2f), Size(size.width * level, row - 4f))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Label("≈30 / 45 / 67 Hz", Modifier.weight(1f), color = skin.dim, mono = true)
            Readout(Modifier.weight(1f), align = TextAlign.End) { "COMP -%.1f dB".format(Telemetry.subGrDb) }
        }
        KnobRow {
            Knob("DEEP 30", p.subDeep, 0f, 1f, 0.5f, pct(p.subDeep)) { v -> change { it.copy(subDeep = v) } }
            Knob("SUB 45", p.subMid, 0f, 1f, 0.6f, pct(p.subMid)) { v -> change { it.copy(subMid = v) } }
            Knob("PUNCH 67", p.subPunch, 0f, 1f, 0.4f, pct(p.subPunch)) { v -> change { it.copy(subPunch = v) } }
        }
        KnobRow {
            Knob("INTENSIDAD", p.subIntensity, 0f, 1f, 0.4f, pct(p.subIntensity), diameter = 66.dp) { v ->
                change { it.copy(subIntensity = v) }
            }
            Knob("COMPRESIÓN", p.subComp, 0f, 1f, 0.5f, pct(p.subComp), diameter = 66.dp) { v ->
                change { it.copy(subComp = v) }
            }
        }
    }
}

// ───────── Espectrómetro (skins 4 y 5) ─────────
@Composable
fun SpectrometerUnit() {
    val skin = LocalSkin.current
    val frame = LocalFrame.current
    val bands = remember { FloatArray(31) }
    val path = remember { Path() }
    RackUnit("REAL-TIME AUDIO SPECTROMETER", "31 BANDAS • AL RITMO DE LA MÚSICA") {
        Screen(150.dp, Modifier.fillMaxWidth()) {
            BeatClock.spectrum(bands)
            val slot = size.width / 31
            for (b in 0 until 31) {
                val level = ((bands[b] + 70f) / 70f).coerceIn(0f, 1f)
                val color = if (skin.rainbow) {
                    RAINBOW[b * RAINBOW.size / 31]
                } else {
                    if (b < 16) Color(0xFF2EE66B) else skin.glow
                }
                for (k in 0 until 18) {
                    val on = level * 18 > k
                    drawRect(
                        color.copy(alpha = if (on) 0.9f else 0.07f),
                        Offset(b * slot, size.height - (k + 1) * size.height / 18),
                        Size(slot - 3f, size.height / 18 - 3f)
                    )
                }
            }
            path.reset()
            val phase = (frame.value % 3_000_000_000L) / 3_000_000_000f * 2f * PI.toFloat()
            for (i in 0..90) {
                val x = size.width * i / 90
                val level = ((bands[i * 30 / 90] + 70f) / 70f).coerceIn(0f, 1f)
                val y = size.height * 0.55f + sin(i * 0.33f + phase) * level * size.height * 0.36f
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            val brush = Brush.horizontalGradient(if (skin.rainbow) RAINBOW else listOf(skin.accent, skin.glow))
            drawPath(path, brush, alpha = 0.3f, style = Stroke(9.dp.toPx()))
            drawPath(path, brush, style = Stroke(2.dp.toPx()))
        }
    }
}

// ───────── Tono: Bass / Mid / Treble / Gain ─────────
@Composable
private fun ToneFader(label: String, value: Float, modifier: Modifier, onChange: (Float) -> Unit) {
    val skin = LocalSkin.current
    val send by rememberUpdatedState(onChange)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Label(label, size = 11.sp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(120.dp)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        fun move(y: Float) {
                            val v = (0.5f - y / size.height) * 24f
                            send(((v * 2).roundToInt() / 2f).coerceIn(-12f, 12f))
                        }
                        val down = awaitFirstDown()
                        down.consume()
                        move(down.position.y)
                        while (true) {
                            val event = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!event.pressed) break
                            event.consume()
                            move(event.position.y)
                        }
                    }
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val x = size.width / 2
                for (i in 0..8) {
                    val y = size.height * (0.08f + 0.105f * i)
                    drawRect(skin.dim.copy(alpha = 0.5f), Offset(x - 24.dp.toPx(), y), Size(10.dp.toPx(), 1f))
                    drawRect(skin.dim.copy(alpha = 0.5f), Offset(x + 14.dp.toPx(), y), Size(10.dp.toPx(), 1f))
                }
                drawRoundRect(Color.Black, Offset(x - 3.dp.toPx(), 4f), Size(6.dp.toPx(), size.height - 8f), CornerRadius(6f))
                val y = size.height * (0.5f - value / 24f * 0.84f)
                val cap = if (skin.ring != Color.Transparent) skin.ring else Color(0xFFD9DCE1)
                drawRoundRect(
                    Brush.verticalGradient(listOf(cap, Color(0xFF55585E), cap), y - 13.dp.toPx(), y + 13.dp.toPx()),
                    Offset(x - 11.dp.toPx(), y - 13.dp.toPx()), Size(22.dp.toPx(), 26.dp.toPx()), CornerRadius(6f)
                )
                drawRect(Color.White, Offset(x - 11.dp.toPx(), y - 1f), Size(22.dp.toPx(), 2f))
            }
        }
        Label("%+.1f dB".format(value), color = skin.dim, mono = true)
    }
}

private class Preset(val name: String, val bass: Float, val mid: Float, val treble: Float, val gain: Float)

private val PRESETS = listOf(
    Preset("DANCE", 5f, -1f, 3f, -2f),
    Preset("ROCK", 3f, 1.5f, 3f, -2f),
    Preset("HIPHOP", 6f, -1.5f, 1.5f, -2.5f),
    Preset("FLAT", 0f, 0f, 0f, 0f),
    Preset("NORMAL", 2f, 0f, 1.5f, -1f),
    Preset("POP", 2f, 2f, 2.5f, -1.5f)
)

@Composable
fun ToneUnit() {
    val p = RackStore.params
    RackUnit("TONE CONTROL", "ACTIVO CON EL MÓDULO 4 (EQ)", p.on(Mod.EQ)) {
        Row(Modifier.fillMaxWidth()) {
            ToneFader("Bass", p.toneBass, Modifier.weight(1f)) { v -> change { it.copy(toneBass = v) } }
            ToneFader("Mid", p.toneMid, Modifier.weight(1f)) { v -> change { it.copy(toneMid = v) } }
            ToneFader("Treble", p.toneTreble, Modifier.weight(1f)) { v -> change { it.copy(toneTreble = v) } }
            ToneFader("Gain", p.toneGain, Modifier.weight(1f)) { v -> change { it.copy(toneGain = v) } }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            PRESETS.forEachIndexed { i, s ->
                if (i > 0) Gap(3.dp)
                val on = p.toneBass == s.bass && p.toneMid == s.mid && p.toneTreble == s.treble && p.toneGain == s.gain
                HwButton(s.name, on, Modifier.weight(1f), textSize = 8.sp) {
                    change { it.copy(toneBass = s.bass, toneMid = s.mid, toneTreble = s.treble, toneGain = s.gain) }
                }
            }
        }
    }
}

// ───────── Cargar skin (página de controles) ─────────
@Composable
private fun SkinRow(name: String, selected: Boolean, onClick: () -> Unit) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(6.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .height(32.dp)
            .background(skin.screen.copy(alpha = if (selected) 0.9f else 0.55f), shape)
            .border(1.dp, if (selected) skin.accent else Color.Black, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Label(name, Modifier.weight(1f), color = if (selected) skin.glow else skin.ink, size = 11.sp, mono = true)
        Led(if (selected) skin.accent else Color(0xFF2A0A0D), 10.dp)
    }
}

@Composable
fun SkinUnit() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                if (RackStore.loadImage(context, uri)) {
                    RackStore.skin = CUSTOM_SKIN
                    message = "IMAGEN APLICADA AL LADO 1"
                } else {
                    message = "NO SE PUDO LEER LA IMAGEN"
                }
            }
        }
    }
    RackUnit("CARGAR SKIN", "CARÁTULA DEL RACK (LADO 1)") {
        SKINS.forEachIndexed { i, s -> SkinRow(s.name, RackStore.skin == i) { RackStore.skin = i } }
        if (RackStore.customImage != null) {
            SkinRow("6. MI IMAGEN", RackStore.skin == CUSTOM_SKIN) { RackStore.skin = CUSTOM_SKIN }
        }
        HwButton("CARGAR IMAGEN COMO SKIN", false, Modifier.fillMaxWidth().padding(top = 6.dp)) {
            picker.launch(arrayOf("image/*"))
        }
        if (message.isNotEmpty()) Label(message, Modifier.padding(top = 4.dp), mono = true)
    }
}
