package com.lalocf.cubehost.core

import android.app.ActivityManager
import android.content.Context
import android.os.Build

enum class Tier(val label: String) { LOW("Gama de entrada"), MID("Gama media"), HIGH("Gama alta") }

/** Cuánto esfuerzo se le pide al teléfono. */
enum class PowerMode(val label: String, val desc: String) {
    AUTO("Automático", "La app elige según tu teléfono"),
    SAVER("Fresco", "Menos calor, batería y RAM. Aparecen menos mobs y se ve menos lejos"),
    BALANCED("Equilibrado", "Buen rendimiento sin calentar de más"),
    MAX("Máximo", "Usa todos los núcleos. Se calienta más"),
}

/** Lo que tiene este teléfono y cuánta memoria le conviene al servidor. */
object Device {
    var totalMb = 4096
        private set
    var is64 = true
        private set
    val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    private lateinit var am: ActivityManager

    fun init(ctx: Context) {
        am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        totalMb = info().totalMem.let { (it / 1024 / 1024).toInt() }
        is64 = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty() && Build.SUPPORTED_ABIS.firstOrNull() in Build.SUPPORTED_64_BIT_ABIS
    }

    private fun info() = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }

    /** Memoria que Android dice que todavía puede dar. */
    val availableMb: Int get() = (info().availMem / 1024 / 1024).toInt()

    val tier: Tier
        get() = when {
            totalMb < 3400 || !is64 -> Tier.LOW
            totalMb < 6500 -> Tier.MID
            else -> Tier.HIGH
        }

    val minRam get() = if (tier == Tier.LOW) 512 else 1024

    /** Tope para el control deslizante. Un proceso de 32 bits no puede pedir mucho más de 1 GB seguido. */
    val maxRam: Int
        get() = when {
            !is64 -> (totalMb * 0.45f).toInt().coerceIn(640, 1024)
            tier == Tier.LOW -> (totalMb * 0.45f).toInt().coerceIn(768, 1536)
            else -> (totalMb * 0.62f).toInt().coerceIn(1024, 12288)
        } / 128 * 128

    /** Memoria recomendada: deja libre lo que Android necesita para no matar al servidor. */
    val recommendedRam: Int
        get() = when {
            totalMb < 2300 -> 640
            totalMb < 3400 || !is64 -> 896
            totalMb < 4400 -> 1280
            totalMb < 6500 -> 1792
            totalMb < 7300 -> 2560
            else -> 3072
        }.coerceAtMost(maxRam)

    val summary: String
        get() = String.format(java.util.Locale.US, "%s · %.1f GB de RAM · %d núcleos · %s bits", tier.label, totalMb / 1024f, cores, if (is64) "64" else "32")
}

/** Todo lo que cambia según el modo de energía. */
data class PowerProfile(
    val name: String, val processors: Int?, val viewDistance: Int, val simulationDistance: Int,
    val monsters: Int, val animals: Int, val water: Int, val ambient: Int, val monsterTicks: Int, val spawnRange: Int,
    val activationMonsters: Int, val activationAnimals: Int, val activationMisc: Int,
) {
    companion object {
        private val SAVER = PowerProfile("Fresco", 3, 4, 3, 28, 6, 3, 1, 6, 3, 20, 14, 8)
        private val BALANCED = PowerProfile("Equilibrado", 4, 6, 4, 50, 8, 5, 5, 2, 5, 26, 24, 12)
        private val MAX = PowerProfile("Máximo", null, 10, 6, 70, 10, 5, 15, 1, 8, 32, 32, 16)

        fun of(mode: PowerMode): PowerProfile = when (mode) {
            PowerMode.SAVER -> SAVER
            PowerMode.BALANCED -> BALANCED
            PowerMode.MAX -> MAX
            PowerMode.AUTO -> if (Device.tier == Tier.LOW) SAVER else BALANCED
        }

        val current get() = of(Settings.current.powerMode)
    }
}
