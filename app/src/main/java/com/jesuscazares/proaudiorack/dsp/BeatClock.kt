package com.jesuscazares.proaudiorack.dsp

/**
 * El reproductor procesa audio antes de que suene (búfer de salida). Aquí cada bloque
 * se anota con la hora en que se oirá, para que las luces vayan con la música.
 */
object BeatClock {
    private const val SIZE = 1024
    private val times = LongArray(SIZE)
    private val flashes = FloatArray(SIZE)
    private val spectra = FloatArray(SIZE * 31)
    private var head = 0
    private var count = 0
    private var next = 0L
    private var pausedAt = 0L
    private var pausedTotal = 0L

    var clock: () -> Long = { System.nanoTime() }

    private fun now(): Long = (if (pausedAt != 0L) pausedAt else clock()) - pausedTotal

    @Synchronized
    fun setPaused(paused: Boolean) {
        if (paused && pausedAt == 0L) {
            pausedAt = clock()
        } else if (!paused && pausedAt != 0L) {
            pausedTotal += clock() - pausedAt
            pausedAt = 0L
        }
    }

    @Synchronized
    fun reset() {
        count = 0
        next = 0L
    }

    @Synchronized
    fun push(durationNs: Long, flash: Float, spectrum: FloatArray) {
        next = maxOf(next, now())
        times[head] = next
        flashes[head] = flash
        spectrum.copyInto(spectra, head * 31)
        head = (head + 1) % SIZE
        if (count < SIZE) count++
        next += durationNs
    }

    private fun index(): Int {
        val t = now()
        for (back in 1..count) {
            val i = (head - back + SIZE) % SIZE
            if (times[i] <= t) return if (t - times[i] < 250_000_000L) i else -1
        }
        return -1
    }

    @Synchronized
    fun flash(): Float {
        val i = index()
        return if (i < 0 || pausedAt != 0L) 0f else flashes[i]
    }

    @Synchronized
    fun spectrum(out: FloatArray) {
        val i = index()
        if (i < 0 || pausedAt != 0L) out.fill(-90f) else spectra.copyInto(out, 0, i * 31, i * 31 + 31)
    }
}
