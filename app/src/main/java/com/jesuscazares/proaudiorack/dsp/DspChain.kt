package com.jesuscazares.proaudiorack.dsp

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Cadena en serie, 32-bit float:
 * AI EQ → Subgraves → Subarmónicos → EQ31 → Enhancer → Crystalizer → Crossover → AGC → Limitador → salida.
 * El AGC va antes del limitador para que su BOOST nunca pase del techo.
 * Cada hilo de audio usa su propia instancia.
 */
/** [live] = false al convertir archivos: no alimenta el reloj de animación. */
class DspChain(val sampleRate: Int, private val live: Boolean = true) {
    private val sr = sampleRate.toFloat()

    private val subHarmonic = SubHarmonic(sr)
    private val ids = intArrayOf(Mod.AI, Mod.EPICENTER, Mod.SUBGEN, Mod.EQ, Mod.BBE, Mod.CRYSTAL, Mod.XOVER, Mod.AGC)
    private val modules: Array<RackModule> = arrayOf(
        AiAutoEq(sr), SubRestorer(sr), subHarmonic, GraphicEq(sr),
        SonicEnhancer(sr), Crystalizer(sr), StereoCrossover(sr), MegamixAgc(sr)
    )
    private val source = FloatArray(BLOCK)
    private var trimNow = -1f
    private var outLNow = -1f
    private var outRNow = -1f
    private val gainCoef = timeCoef(15f, sr)
    private var delayNow = 0
    private val beatFilter = Biquad().lowPass(140f, 0.7f, sr)
    private var beatAverage = 0f
    private var flash = 0f
    private val limiter = SmartLimiter(sr)

    private var last: RackParams? = null
    private val wet = FloatArray(Mod.COUNT)
    private val fadeStep = 1f / (sr * 0.010f) // crossfade de 10 ms al encender/apagar
    private var dryL = FloatArray(BLOCK)
    private var dryR = FloatArray(BLOCK)

    private val syncL = DelayLine((sr * 0.26f).toInt())
    private val syncR = DelayLine((sr * 0.26f).toInt())

    private val fft = Fft(2048)
    private val window = FloatArray(2048) { 0.5f - 0.5f * kotlin.math.cos(2.0 * kotlin.math.PI * it / 2047).toFloat() }
    private val collect = FloatArray(2048)
    private val re = FloatArray(2048)
    private val im = FloatArray(2048)
    private var fill = 0

    private val kShelf = arrayOf(Biquad().highShelf(1500f, 4f, sr), Biquad().highShelf(1500f, 4f, sr))
    private val kHigh = arrayOf(Biquad().highPass(38f, 0.5f, sr), Biquad().highPass(38f, 0.5f, sr))
    private var loudness = 0f
    private val loudCoef = timeCoef(400f, sr)

    private val tl = FloatArray(BLOCK)
    private val tr = FloatArray(BLOCK)

    /** Procesa [n] muestras estéreo en sitio. */
    fun process(l: FloatArray, r: FloatArray, n: Int, p: RackParams) {
        if (p !== last) {
            for (k in modules.indices) {
                val id = ids[k]
                modules[k].update(p)
                if (last == null) wet[id] = if (p.on(id)) 1f else 0f
            }
            limiter.update(p)
            last = p
        }
        var offset = 0
        while (offset < n) {
            val count = min(BLOCK, n - offset)
            l.copyInto(tl, 0, offset, offset + count)
            r.copyInto(tr, 0, offset, offset + count)
            block(tl, tr, count, p)
            tl.copyInto(l, offset, 0, count)
            tr.copyInto(r, offset, 0, count)
            offset += count
        }
    }

    private fun block(l: FloatArray, r: FloatArray, n: Int, p: RackParams) {
        val trim = if (p.master) dbToLin(p.inputTrimDb) else 1f
        var inL = 0f
        var inR = 0f
        for (i in 0 until n) {
            inL = max(inL, abs(l[i]))
            inR = max(inR, abs(r[i]))
            trimNow = if (trimNow < 0f) trim else trim + gainCoef * (trimNow - trim)
            l[i] *= trimNow
            r[i] *= trimNow
        }
        Telemetry.inL = inL
        Telemetry.inR = inR

        subHarmonic.source = source
        for (k in modules.indices) {
            val id = ids[k]
            val module = modules[k]
            if (id == Mod.EPICENTER) for (i in 0 until n) source[i] = (l[i] + r[i]) * 0.5f
            val goal = if (p.on(id)) 1f else 0f
            if (goal == 0f && wet[id] == 0f) continue
            l.copyInto(dryL, 0, 0, n)
            r.copyInto(dryR, 0, 0, n)
            module.process(l, r, n)
            if (goal != 1f || wet[id] != 1f) {
                var w = wet[id]
                for (i in 0 until n) {
                    w = if (goal > w) min(goal, w + fadeStep) else max(goal, w - fadeStep)
                    l[i] = dryL[i] + (l[i] - dryL[i]) * w
                    r[i] = dryR[i] + (r[i] - dryR[i]) * w
                }
                wet[id] = w
            }
        }

        val outGainL = dbToLin(p.outLeftDb)
        val outGainR = dbToLin(p.outRightDb)
        for (i in 0 until n) {
            outLNow = if (outLNow < 0f) outGainL else outGainL + gainCoef * (outLNow - outGainL)
            outRNow = if (outRNow < 0f) outGainR else outGainR + gainCoef * (outRNow - outGainR)
            l[i] *= outLNow
            r[i] *= outRNow
        }
        limiter.process(l, r, n)

        var outL = 0f
        var outR = 0f
        val delay = if (p.tvMode) (p.lipSyncMs * 0.001f * sr).toInt() else 0
        var low = 0f
        for (i in 0 until n) {
            val a = kHigh[0].process(kShelf[0].process(l[i]))
            val b = kHigh[1].process(kShelf[1].process(r[i]))
            val sq = a * a + b * b
            loudness = sq + loudCoef * (loudness - sq)
            collect[fill++] = (l[i] + r[i]) * 0.5f
            if (fill == 2048) {
                analyze()
                fill = 0
            }
            val bass = beatFilter.process((l[i] + r[i]) * 0.5f)
            low += bass * bass
            // El retardo se desliza poco a poco para que la perilla no truene.
            if (i % 4 == 0 && delayNow != delay) delayNow += if (delay > delayNow) 1 else -1
            l[i] = syncL.process(l[i], delayNow)
            r[i] = syncR.process(r[i], delayNow)
            outL = max(outL, abs(l[i]))
            outR = max(outR, abs(r[i]))
        }
        Telemetry.outL = outL
        Telemetry.outR = outR
        Telemetry.lufs = -0.691f + 10f * kotlin.math.log10(max(loudness, 1e-7f))
        Telemetry.sampleRate = sampleRate

        // Detector de golpes para el destello del nombre.
        val energy = low / max(n, 1)
        flash = if (energy > beatAverage * 1.35f && energy > 2e-4f && flash < 0.5f) 1f
        else flash * kotlin.math.exp(-n / (sr * 0.12f))
        beatAverage += (energy - beatAverage) * min(1f, n / (sr * 0.35f))
        if (live) BeatClock.push(n * 1_000_000_000L / sampleRate, flash, Telemetry.spectrum)
    }

    private fun analyze() {
        for (i in 0 until 2048) {
            re[i] = collect[i] * window[i]
            im[i] = 0f
        }
        fft.transform(re, im)
        val hz = sr / 2048f
        for (b in 0 until 31) {
            val from = max(1, (ISO_BANDS[b] / 1.122f / hz).toInt())
            val to = min(1023, max(from, (ISO_BANDS[b] * 1.122f / hz).toInt()))
            var peak = 0f
            for (k in from..to) peak = max(peak, re[k] * re[k] + im[k] * im[k])
            Telemetry.spectrum[b] = 10f * kotlin.math.log10(max(peak / (512f * 512f), 1e-9f))
        }
    }

    companion object {
        const val BLOCK = 512
    }
}
