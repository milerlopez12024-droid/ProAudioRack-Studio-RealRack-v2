package com.jesuscazares.proaudiorack

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.jesuscazares.proaudiorack.audio.PlayerHub
import com.jesuscazares.proaudiorack.audio.RackStore
import com.jesuscazares.proaudiorack.ui.AgcUnit
import com.jesuscazares.proaudiorack.ui.AiEqUnit
import com.jesuscazares.proaudiorack.ui.AmpUnit
import com.jesuscazares.proaudiorack.ui.CRIMSON
import com.jesuscazares.proaudiorack.ui.ConverterUnit
import com.jesuscazares.proaudiorack.ui.CrossoverUnit
import com.jesuscazares.proaudiorack.ui.CrystalUnit
import com.jesuscazares.proaudiorack.ui.EcoUnit
import com.jesuscazares.proaudiorack.ui.EnhancerUnit
import com.jesuscazares.proaudiorack.ui.EqUnit
import com.jesuscazares.proaudiorack.ui.Header
import com.jesuscazares.proaudiorack.ui.LimiterUnit
import com.jesuscazares.proaudiorack.ui.LocalFrame
import com.jesuscazares.proaudiorack.ui.LocalSkin
import com.jesuscazares.proaudiorack.ui.LocalTick
import com.jesuscazares.proaudiorack.ui.PlayerUnit
import com.jesuscazares.proaudiorack.ui.PlaylistUnit
import com.jesuscazares.proaudiorack.ui.LiveUnit
import com.jesuscazares.proaudiorack.ui.SkinUnit
import com.jesuscazares.proaudiorack.ui.SpectrometerUnit
import com.jesuscazares.proaudiorack.ui.SubGenUnit
import com.jesuscazares.proaudiorack.ui.SubUnit
import com.jesuscazares.proaudiorack.ui.ToneUnit
import com.jesuscazares.proaudiorack.ui.skinFor

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RackStore.load(this)
        setContent { RackApp() }
    }

    override fun onStop() {
        RackStore.save()
        super.onStop()
    }
}

@Composable
private fun RackApp() {
    val context = LocalContext.current
    val frame = remember { mutableStateOf(0L) }
    val tick = remember { mutableStateOf(0) }
    val first = rememberLazyListState()
    val second = rememberLazyListState()

    LaunchedEffect(Unit) { RackStore.restoreImage(context) }
    LaunchedEffect(Unit) { PlayerHub.restore(context) }

    // Un solo reloj para todos los medidores. En modo ECO se detiene.
    LaunchedEffect(RackStore.eco) {
        var last = 0L
        var drawn = 0L
        while (!RackStore.eco) {
            withFrameNanos { now ->
                // Máximo 60 fps aunque la pantalla sea de 120 Hz.
                if (now - drawn >= 15_000_000L) {
                    drawn = now
                    frame.value = now
                }
                if (now - last > 100_000_000L) {
                    last = now
                    tick.value = tick.value + 1
                }
            }
        }
    }

    CompositionLocalProvider(LocalFrame provides frame, LocalTick provides tick) {
        Box(Modifier.fillMaxSize().background(Color(0xFF08080A)).safeDrawingPadding()) {
            Crossfade(targetState = RackStore.page, label = "lado") { page ->
                val skin = if (page == 0) skinFor(RackStore.skin, RackStore.customImage) else CRIMSON
                CompositionLocalProvider(LocalSkin provides skin) {
                    LazyColumn(Modifier.fillMaxSize(), state = if (page == 0) first else second) {
                        item(key = "header") { Header() }
                        if (page == 0) {
                            if (skin.extras) item(key = "spectrum") { SpectrometerUnit() }
                            item(key = "ai") { AiEqUnit() }
                            item(key = "sub") { SubUnit() }
                            item(key = "subgen") { SubGenUnit() }
                            item(key = "eq") { EqUnit() }
                            item(key = "enhancer") { EnhancerUnit() }
                            item(key = "crystal") { CrystalUnit() }
                            item(key = "xover") { CrossoverUnit() }
                            item(key = "limiter") { LimiterUnit() }
                            item(key = "agc") { AgcUnit() }
                            item(key = "tone") { ToneUnit() }
                        } else {
                            item(key = "skins") { SkinUnit() }
                            item(key = "player") { PlayerUnit() }
                            item(key = "playlist") { PlaylistUnit() }
                            item(key = "live") { LiveUnit() }
                            item(key = "converter") { ConverterUnit() }
                            item(key = "amp") { AmpUnit() }
                            item(key = "eco") { EcoUnit() }
                        }
                    }
                }
            }
        }
    }
}
