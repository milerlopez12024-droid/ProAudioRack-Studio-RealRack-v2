package com.jesuscazares.proaudiorack.audio

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jesuscazares.proaudiorack.dsp.RackParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Estado compartido: la UI escribe, los hilos de audio leen [audioParams]. */
object RackStore {
    var params by mutableStateOf(RackParams())
        private set

    @Volatile
    var audioParams: RackParams = RackParams()
        private set

    var skin by mutableStateOf(0)
    var customImage by mutableStateOf<ImageBitmap?>(null)
        private set
    var page by mutableStateOf(0)
    var eco by mutableStateOf(false)
    var capturing by mutableStateOf(false)
    var captureStatus by mutableStateOf("EN ESPERA")
    var alarmOutput by mutableStateOf(false)

    private var prefs: SharedPreferences? = null

    fun update(change: (RackParams) -> RackParams) {
        val next = change(params)
        params = next
        audioParams = next
    }

    fun load(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("rack", Context.MODE_PRIVATE)
        prefs = p
        val d = RackParams()
        fun f(key: String, def: Float) = p.getFloat(key, def)
        fun b(key: String, def: Boolean) = p.getBoolean(key, def)
        update {
            d.copy(
                master = b("master", d.master),
                power = List(d.power.size) { b("pw$it", d.power[it]) },
                inputTrimDb = f("trim", d.inputTrimDb),
                aiSens = f("aiSens", d.aiSens),
                epWide = f("epWide", d.epWide),
                epSweepHz = f("epSweep", d.epSweepHz),
                epEffect = f("epEffect", d.epEffect),
                epSub = f("epSub", d.epSub),
                eqGains = List(31) { f("eq$it", 0f) },
                eqIn = b("eqIn", d.eqIn),
                eqRange12 = b("eqRange", d.eqRange12),
                fbq = b("fbq", d.fbq),
                eqComp = b("eqComp", d.eqComp),
                eqLimiter = b("eqLim", d.eqLimiter),
                bbeContourA = f("conA", d.bbeContourA),
                bbeProcessA = f("proA", d.bbeProcessA),
                bbeContourB = f("conB", d.bbeContourB),
                bbeProcessB = f("proB", d.bbeProcessB),
                bbeLink = b("link", d.bbeLink),
                cryClarity = f("clarity", d.cryClarity),
                cryAir = f("air", d.cryAir),
                cryPresence = f("presence", d.cryPresence),
                ambMix = f("ambMix", d.ambMix),
                ambTimeMs = f("ambTime", d.ambTimeMs),
                xGainDb = f("xGain", d.xGainDb),
                xLowHz = f("xLowHz", d.xLowHz),
                xHighHz = f("xHighHz", d.xHighHz),
                xLowDb = f("xLowDb", d.xLowDb),
                xMidDb = f("xMidDb", d.xMidDb),
                xHighDb = f("xHighDb", d.xHighDb),
                xThreeWay = b("x3", d.xThreeWay),
                limThresholdDb = f("limTh", d.limThresholdDb),
                limReleaseMs = f("limRel", d.limReleaseMs),
                limRatio = f("limRatio", d.limRatio),
                agcTargetDb = f("agcTarget", d.agcTargetDb),
                agcSpeed = f("agcSpeed", d.agcSpeed),
                agcMaxBoostDb = f("agcBoost", d.agcMaxBoostDb),
                outLeftDb = f("outL", d.outLeftDb),
                outRightDb = f("outR", d.outRightDb),
                lipSyncMs = f("lip", d.lipSyncMs),
                tvMode = b("tv", d.tvMode),
                subIntensity = f("sgInt", d.subIntensity),
                subDeep = f("sgDeep", d.subDeep),
                subMid = f("sgMid", d.subMid),
                subPunch = f("sgPunch", d.subPunch),
                subComp = f("sgComp", d.subComp),
                toneBass = f("tBass", d.toneBass),
                toneMid = f("tMid", d.toneMid),
                toneTreble = f("tTreble", d.toneTreble),
                toneGain = f("tGain", d.toneGain)
            )
        }
        skin = p.getInt("skin", 0)
        alarmOutput = b("alarm", false)
    }

    /** Carga la imagen elegida como carátula (reducida para no gastar memoria). */
    suspend fun loadImage(context: Context, uri: Uri): Boolean {
        val bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            }.getOrNull()
        } ?: return false
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        customImage = bitmap.asImageBitmap()
        prefs?.edit()?.putString("image", uri.toString())?.apply()
        return true
    }

    suspend fun restoreImage(context: Context) {
        val saved = prefs?.getString("image", null) ?: return
        if (customImage == null) loadImage(context, Uri.parse(saved))
    }

    fun save() {
        val p = prefs ?: return
        val s = params
        val e = p.edit()
        e.putBoolean("master", s.master)
        s.power.forEachIndexed { i, v -> e.putBoolean("pw$i", v) }
        s.eqGains.forEachIndexed { i, v -> e.putFloat("eq$i", v) }
        e.putFloat("trim", s.inputTrimDb).putFloat("aiSens", s.aiSens)
        e.putFloat("epWide", s.epWide).putFloat("epSweep", s.epSweepHz)
        e.putFloat("epEffect", s.epEffect).putFloat("epSub", s.epSub)
        e.putBoolean("eqIn", s.eqIn).putBoolean("eqRange", s.eqRange12)
        e.putBoolean("fbq", s.fbq).putBoolean("eqComp", s.eqComp).putBoolean("eqLim", s.eqLimiter)
        e.putFloat("conA", s.bbeContourA).putFloat("proA", s.bbeProcessA)
        e.putFloat("conB", s.bbeContourB).putFloat("proB", s.bbeProcessB)
        e.putBoolean("link", s.bbeLink)
        e.putFloat("clarity", s.cryClarity).putFloat("air", s.cryAir).putFloat("presence", s.cryPresence)
        e.putFloat("ambMix", s.ambMix).putFloat("ambTime", s.ambTimeMs)
        e.putFloat("xGain", s.xGainDb).putFloat("xLowHz", s.xLowHz).putFloat("xHighHz", s.xHighHz)
        e.putFloat("xLowDb", s.xLowDb).putFloat("xMidDb", s.xMidDb).putFloat("xHighDb", s.xHighDb)
        e.putBoolean("x3", s.xThreeWay)
        e.putFloat("limTh", s.limThresholdDb).putFloat("limRel", s.limReleaseMs).putFloat("limRatio", s.limRatio)
        e.putFloat("agcTarget", s.agcTargetDb).putFloat("agcSpeed", s.agcSpeed).putFloat("agcBoost", s.agcMaxBoostDb)
        e.putFloat("outL", s.outLeftDb).putFloat("outR", s.outRightDb).putFloat("lip", s.lipSyncMs)
        e.putBoolean("tv", s.tvMode).putFloat("sgInt", s.subIntensity).putFloat("sgDeep", s.subDeep)
        e.putFloat("sgMid", s.subMid).putFloat("sgPunch", s.subPunch).putFloat("sgComp", s.subComp)
        e.putFloat("tBass", s.toneBass).putFloat("tMid", s.toneMid)
        e.putFloat("tTreble", s.toneTreble).putFloat("tGain", s.toneGain)
        e.putInt("skin", skin).putBoolean("alarm", alarmOutput)
        e.apply()
    }
}
