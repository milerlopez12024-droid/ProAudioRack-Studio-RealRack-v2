package com.jesuscazares.proaudiorack.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.jesuscazares.proaudiorack.audio.OfflineConverter
import com.jesuscazares.proaudiorack.audio.OutputRoute
import com.jesuscazares.proaudiorack.audio.PlayerHub
import com.jesuscazares.proaudiorack.audio.RackAudioService
import com.jesuscazares.proaudiorack.audio.RackStore
import com.jesuscazares.proaudiorack.audio.ShizukuHelper
import com.jesuscazares.proaudiorack.audio.detectRoute
import com.jesuscazares.proaudiorack.dsp.Telemetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private fun clock(ms: Long): String = "%02d:%02d".format(ms / 60000, ms / 1000 % 60)

// ───────── Reproductor ─────────
@Composable
private fun Transport(label: String, icon: Int, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(6.dp)
    val color = if (active) skin.accent else Color(0xFFD8D8DC)
    Column(
        modifier
            .height(52.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFF35363C), Color(0xFF151619))), shape)
            .border(1.dp, if (active) skin.accent else Color.Black, shape)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(Modifier.size(width = 40.dp, height = 18.dp)) {
            val h = size.height * 0.7f
            val top = size.height * 0.15f
            val x = size.width * 0.5f
            drawCircle(if (active) skin.accent else Color(0xFF4A1015), 3.dp.toPx(), Offset(x * 0.3f, size.height / 2))
            fun triangle(left: Float, right: Boolean) {
                val path = Path()
                path.moveTo(if (right) left else left + h * 0.8f, top)
                path.lineTo(if (right) left + h * 0.8f else left, top + h / 2)
                path.lineTo(if (right) left else left + h * 0.8f, top + h)
                path.close()
                drawPath(path, color)
            }
            fun bar(left: Float, w: Float) = drawRect(color, Offset(left, top), Size(w, h))
            val u = h * 0.22f
            when (icon) {
                0 -> { bar(x, u); triangle(x + u, false) }
                1 -> triangle(x, true)
                2 -> { bar(x, u * 1.4f); bar(x + u * 2.4f, u * 1.4f) }
                3 -> bar(x, h)
                else -> { triangle(x, true); bar(x + h * 0.8f, u) }
            }
        }
        Label(label, color = color, size = 9.sp)
    }
}

@Composable
fun PlayerUnit() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val skin = LocalSkin.current
    val frame = LocalFrame.current
    val track = PlayerHub.tracks.getOrNull(PlayerHub.index)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch { PlayerHub.add(context, uris) }
    }
    RackUnit("RACK RECORDER • REPRODUCTOR", "ARCHIVOS LOCALES CON TODA LA CADENA DSP", PlayerHub.playing) {
        Row(Modifier.fillMaxWidth().background(skin.screen).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            // Disco que gira mientras suena.
            Canvas(Modifier.size(62.dp).graphicsLayer()) {
                val angle = if (PlayerHub.playing) (frame.value / 5_000_000L % 360L).toFloat() else 0f
                val r = size.minDimension / 2
                drawCircle(Color(0xFF111114), r)
                for (k in 3..8) drawCircle(Color.White.copy(alpha = 0.08f), r * k / 9f, style = Stroke(1f))
                rotate(angle) {
                    drawArc(skin.glow.copy(alpha = 0.35f), -30f, 60f, true)
                }
                drawCircle(skin.accent, r * 0.3f)
                drawCircle(Color(0xFFE8E8E8), r * 0.07f)
            }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Label(track?.title ?: "CARGA TUS CANCIONES", color = skin.glow, size = 13.sp, mono = true, glow = true)
                Readout(size = 17.sp) { "${clock(PlayerHub.position())} / ${clock(track?.durationMs ?: 0L)}" }
                val rate = track?.sampleRate ?: 0
                Label(if (rate > 0) "%.1f kHz".format(rate / 1000f) else "--.- kHz", color = skin.dim, mono = true)
                if (PlayerHub.error.isNotEmpty()) Label(PlayerHub.error, color = Color(0xFFFFE02E), mono = true)
            }
            HwButton("CARGAR", PlayerHub.loading) { picker.launch(arrayOf("audio/*")) }
        }
        Screen(
            26.dp,
            Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .pointerInput(Unit) { detectTapGestures { PlayerHub.seek(it.x / size.width) } }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ -> PlayerHub.seek(change.position.x / size.width) }
                }
        ) {
            val duration = PlayerHub.tracks.getOrNull(PlayerHub.index)?.durationMs ?: 0L
            val f = if (duration > 0) (PlayerHub.position().toFloat() / duration).coerceIn(0f, 1f) else 0f
            drawRoundRect(skin.glow.copy(alpha = 0.2f), Offset(0f, size.height * 0.3f), Size(size.width, size.height * 0.4f), CornerRadius(8f))
            drawRoundRect(skin.glow, Offset(0f, size.height * 0.3f), Size(size.width * f, size.height * 0.4f), CornerRadius(8f))
            drawCircle(Color.White, size.height * 0.45f, Offset(size.width * f, size.height / 2))
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Transport("PREV", 0, false, Modifier.weight(1f)) { PlayerHub.previous() }
            Gap(4.dp)
            Transport("PLAY", 1, PlayerHub.playing, Modifier.weight(1f)) { PlayerHub.play(context) }
            Gap(4.dp)
            Transport("PAUSE", 2, !PlayerHub.playing && track != null, Modifier.weight(1f)) { PlayerHub.pause() }
            Gap(4.dp)
            Transport("STOP", 3, false, Modifier.weight(1f)) { PlayerHub.stop(context) }
            Gap(4.dp)
            Transport("NEXT", 4, false, Modifier.weight(1f)) { PlayerHub.next() }
        }
    }
}

@Composable
fun PlaylistUnit() {
    val context = LocalContext.current
    val skin = LocalSkin.current
    RackUnit("LISTA DE REPRODUCCIÓN", "${PlayerHub.tracks.size} PISTAS • TOCA PARA REPRODUCIR", PlayerHub.tracks.isNotEmpty()) {
        Column(Modifier.fillMaxWidth().background(skin.screen).padding(6.dp)) {
            if (PlayerHub.tracks.isEmpty()) Label("(VACÍA)", color = skin.dim, mono = true)
            PlayerHub.tracks.forEachIndexed { i, t ->
                Row(
                    Modifier.fillMaxWidth().height(32.dp).clickable { PlayerHub.playAt(context, i) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val color = if (i == PlayerHub.index) skin.glow else skin.dim
                    Label("%02d  %s".format(i + 1, t.title), Modifier.weight(1f), color = color, size = 11.sp, mono = true)
                    Label(clock(t.durationMs), color = color, mono = true)
                    Label("✕", Modifier.clickable { PlayerHub.remove(context, i) }.padding(start = 12.dp, end = 4.dp), color = skin.dim, size = 13.sp)
                }
            }
        }
    }
}

// ───────── Audio en vivo: TV + captura global ─────────
@Composable
fun LiveUnit() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val skin = LocalSkin.current
    val p = RackStore.params
    var shizuku by remember { mutableStateOf("OPCIONAL: EVITA EL DIÁLOGO DE CAPTURA") }
    var route by remember { mutableStateOf(detectRoute(context)) }
    DisposableEffect(Unit) {
        val manager = context.getSystemService(AudioManager::class.java)
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                route = detectRoute(context)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                route = detectRoute(context)
            }
        }
        manager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        onDispose { manager.unregisterAudioDeviceCallback(callback) }
    }
    val projection = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            PlayerHub.pause()
            RackAudioService.startCapture(context, result.resultCode, data)
        } else {
            RackStore.captureStatus = "PERMISO CANCELADO"
        }
    }
    fun ask() {
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection.launch(manager.createScreenCaptureIntent())
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) ask()
        else RackStore.captureStatus = "FALTA PERMISO DE AUDIO"
    }
    RackUnit("AUDIO EN VIVO", "TV LG THINQ & SONIDO GLOBAL", RackStore.capturing || p.tvMode) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                HwButton("TV LG / THINQ LIVE DSP", p.tvMode, Modifier.fillMaxWidth()) {
                    RackStore.update { it.copy(tvMode = !it.tvMode) }
                }
                val name = if (route.second.isEmpty()) route.first.label else route.second
                Label("Salida: $name", Modifier.padding(vertical = 6.dp), color = skin.dim, mono = true)
                HwButton("SONIDO GLOBAL / YOUTUBE", RackStore.capturing, Modifier.fillMaxWidth()) {
                    if (RackStore.capturing) {
                        RackAudioService.stopCapture(context)
                    } else {
                        val wanted = mutableListOf(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= 33) wanted.add(Manifest.permission.POST_NOTIFICATIONS)
                        permissions.launch(wanted.toTypedArray())
                    }
                }
                Label(RackStore.captureStatus, Modifier.padding(top = 6.dp), mono = true)
            }
            Knob("LIP-SYNC", p.lipSyncMs, 0f, 250f, 0f, "${p.lipSyncMs.roundToInt()} ms", diameter = 80.dp) { v ->
                RackStore.update { it.copy(lipSyncMs = v, tvMode = true) }
            }
        }
        for (option in OutputRoute.values()) {
            Row(Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Led(if (route.first == option) CRIMSON.accent else Color(0xFF2A0A0D), 8.dp)
                Gap(8.dp)
                Label(option.label, Modifier.weight(1f))
            }
        }
        Label("Para no oír doble: SALIDA ALARMA y baja multimedia.", Modifier.padding(top = 6.dp), bold = false)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            HwButton(if (RackStore.alarmOutput) "SALIDA ALARMA: SÍ" else "SALIDA ALARMA: NO", RackStore.alarmOutput, Modifier.weight(1f)) {
                RackStore.alarmOutput = !RackStore.alarmOutput
                if (RackStore.capturing) {
                    RackAudioService.stopCapture(context)
                    RackStore.captureStatus = "VUELVE A ENCENDER"
                }
            }
            Gap(4.dp)
            HwButton("SHIZUKU", false, Modifier.weight(1f)) {
                scope.launch { shizuku = withContext(Dispatchers.IO) { ShizukuHelper.grantProjection(context) } }
            }
        }
        Label(shizuku, Modifier.padding(top = 4.dp), color = skin.dim, size = 9.sp)
    }
}

// ───────── Convertidor ─────────
@Composable
fun ConverterUnit() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var aac by remember { mutableStateOf(false) }
    val track = PlayerHub.tracks.getOrNull(PlayerHub.index)
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val picked = PlayerHub.describe(context, uri)
                if (picked != null) OfflineConverter.start(context, picked, aac)
            }
        }
    }
    RackUnit("CONVERTIDOR OFFLINE", "EXPORTA A Music/ProAudioRack_Processed/", OfflineConverter.busy) {
        Label("PISTA: ${track?.title ?: "—"}", size = 11.sp, mono = true)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            HwButton("WAV", !aac, Modifier.weight(1f)) { aac = false }
            Gap(4.dp)
            HwButton("M4A (AAC)", aac, Modifier.weight(1f)) { aac = true }
        }
        Screen(24.dp, Modifier.fillMaxWidth().padding(top = 6.dp)) {
            ledBar(OfflineConverter.progress, 0f, size.height, 32)
        }
        Label(OfflineConverter.message, Modifier.padding(top = 4.dp), mono = true)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            HwButton("✓ PISTA", OfflineConverter.busy, Modifier.weight(1f)) {
                if (track != null) OfflineConverter.start(context, track, aac)
            }
            Gap(4.dp)
            HwButton("♫ ELEGIR", false, Modifier.weight(1f)) { chooser.launch(arrayOf("audio/*")) }
        }
    }
}

// ───────── Amplificador maestro ─────────
@Composable
fun AmpUnit() {
    val p = RackStore.params
    RackUnit("STUDIO POWER AMP", "NIVEL DE SALIDA ESTÉREO", p.master) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Knob("CH A", p.outLeftDb, -24f, 6f, 0f, "%+.1f dB".format(p.outLeftDb), diameter = 90.dp) { v ->
                RackStore.update { it.copy(outLeftDb = v) }
            }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Screen(44.dp, Modifier.fillMaxWidth()) {
                    ledBar(meterPosition(Telemetry.outL), 0f, size.height * 0.4f, 14)
                    ledBar(meterPosition(Telemetry.outR), size.height * 0.6f, size.height * 0.4f, 14)
                }
                Readout(Modifier.fillMaxWidth(), align = TextAlign.Center) {
                    if (Telemetry.limiterGrDb > 3f) "CLIP GUARD" else "IDLE / OK"
                }
            }
            Knob("CH B", p.outRightDb, -24f, 6f, 0f, "%+.1f dB".format(p.outRightDb), diameter = 90.dp) { v ->
                RackStore.update { it.copy(outRightDb = v) }
            }
        }
    }
}

// ───────── Reposo visual ─────────
@Composable
fun EcoUnit() {
    RackUnit("ECO • REPOSO VISUAL", "PAUSA ANIMACIONES • EL AUDIO SIGUE", !RackStore.eco) {
        Screen(46.dp, Modifier.fillMaxWidth()) {
            var x = 0f
            while (x < size.width) {
                drawRoundRect(Color(0xFF000000), Offset(x, 0f), Size(7f, size.height), CornerRadius(4f))
                drawRoundRect(Color(0x33FFFFFF), Offset(x + 7f, 0f), Size(1f, size.height))
                x += 16f
            }
        }
        HwButton(
            if (RackStore.eco) "REANUDAR ANIMACIONES" else "MODO REPOSO VISUAL",
            RackStore.eco,
            Modifier.fillMaxWidth().padding(top = 6.dp)
        ) { RackStore.eco = !RackStore.eco }
    }
}
