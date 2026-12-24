package com.lalocf.cubehost.server

import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Device
import com.lalocf.cubehost.core.PowerProfile
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.Tier
import java.io.File

/**
 * Ajustes para que el servidor gaste menos RAM, batería y calor.
 * Se aplican justo antes de encender, según el modo de energía y el teléfono.
 */
object Tuning {
    /** Opciones de Java. El teléfono de entrada usa el recolector más ligero; los demás devuelven a Android la RAM que no usan. */
    fun jvmArgs(heapMb: Int, light: Boolean): List<String> {
        val p = PowerProfile.current
        val out = mutableListOf(
            // Empezar chico: la memoria se pide conforme hace falta
            "-Xms${if (light) 128 else minOf(512, heapMb)}M", "-Xmx${heapMb}M",
            "-XX:+PerfDisableSharedMem",
            // Netty guarda memoria por cada hilo; con uno alcanza para jugar entre amigos
            "-Dio.netty.allocator.numDirectArenas=1", "-Dio.netty.allocator.numHeapArenas=1", "-Dio.netty.allocator.maxOrder=9",
        )
        if (light) out += listOf(
            "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-XX:ReservedCodeCacheSize=64m",
            // Geyser necesita pila de 1 MB: con menos se apaga al encender (y en 32 bits Java da menos de fábrica)
            "-Xss1M",
            "-XX:MaxDirectMemorySize=96m", "-XX:MinHeapFreeRatio=10", "-XX:MaxHeapFreeRatio=25",
        ) else out += listOf(
            "-XX:+UnlockExperimentalVMOptions", "-XX:+UseG1GC", "-XX:+UseCompactObjectHeaders", "-XX:MaxGCPauseMillis=130",
            "-XX:G1HeapRegionSize=4M", "-XX:G1PeriodicGCInterval=30000", "-XX:MinHeapFreeRatio=10", "-XX:MaxHeapFreeRatio=30",
            "-XX:+UseStringDeduplication",
        )
        // Menos núcleos trabajando a la vez = menos calor
        p.processors?.let { if (it < Device.cores) out += "-XX:ActiveProcessorCount=$it" }
        return out
    }

    /** Al elegir un modo también se acomoda la distancia de visión, que es lo que más pesa. */
    fun choose(mode: com.lalocf.cubehost.core.PowerMode) {
        Settings.update { it.copy(powerMode = mode) }
        val p = PowerProfile.of(mode)
        val props = PropertiesFile()
        if (props.exists) {
            props["view-distance"] = p.viewDistance.toString(); props["simulation-distance"] = p.simulationDistance.toString()
            props.save()
        }
    }

    val lightJava get() = Device.tier == Tier.LOW

    /** Cambia los archivos del servidor. Devuelve lo que cambió, para la consola. */
    fun apply(): List<String> {
        val p = PowerProfile.current
        val s = Settings.current
        val out = mutableListOf<String>()
        val props = PropertiesFile()
        if (props.exists) {
            var dirty = false
            fun put(k: String, v: String) {
                if (props[k] != v) { props[k] = v; dirty = true }
            }
            put("pause-when-empty-seconds", if (s.pauseEmpty) "60" else "-1")
            // En un teléfono de entrada, si nadie tocó la distancia, se baja la que venía de fábrica
            val factory = (props["view-distance"] ?: "10") to (props["simulation-distance"] ?: "10")
            if (Device.tier == Tier.LOW && p.name == "Fresco" && factory in listOf("6" to "4", "10" to "10")) {
                put("view-distance", p.viewDistance.toString()); put("simulation-distance", p.simulationDistance.toString())
                out += "distancia de visión ${p.viewDistance}"
            }
            val f = com.lalocf.cubehost.tools.Automations.fine.value
            if (f.on) { put("view-distance", f.view.toString()); put("simulation-distance", f.sim.toString()) }
            if (dirty) props.save()
        }
        val bukkit = File(AppPaths.serverDir, "bukkit.yml")
        val spigot = File(AppPaths.serverDir, "spigot.yml")
        var n = 0
        fun set(f: File, path: String, v: Any) { if (YamlPatch.set(f, path, v.toString())) n++ }
        val fine = com.lalocf.cubehost.tools.Automations.fine.value
        set(bukkit, "spawn-limits.monsters", if (fine.on) fine.monsters else p.monsters)
        set(bukkit, "spawn-limits.animals", if (fine.on) fine.animals else p.animals)
        set(bukkit, "spawn-limits.water-animals", p.water)
        set(bukkit, "spawn-limits.water-ambient", p.water * 2)
        set(bukkit, "spawn-limits.ambient", p.ambient)
        set(bukkit, "ticks-per.monster-spawns", p.monsterTicks)
        set(spigot, "world-settings.default.mob-spawn-range", if (fine.on) fine.range else p.spawnRange)
        set(spigot, "world-settings.default.entity-activation-range.monsters", p.activationMonsters)
        set(spigot, "world-settings.default.entity-activation-range.animals", p.activationAnimals)
        set(spigot, "world-settings.default.entity-activation-range.misc", p.activationMisc)
        // El perfilador que trae Paper trabaja todo el tiempo en segundo plano; /tps y /mspt funcionan sin él
        YamlPatch.set(File(AppPaths.serverDir, "config/paper-global.yml"), "spark.enabled", (p.name == "Máximo").toString())
        if (n > 0) out += "mobs y distancias del modo ${p.name}"
        return out
    }
}

/**
 * Arreglos para que los plugins funcionen dentro de Android.
 * Varios traen piezas compiladas para Linux de PC que aquí no abren.
 */
object AndroidFixes {
    /** Los programas de Java preguntan "uname -o" para saber si están en Android. El de fábrica contesta "Toybox". */
    fun binPath(): String {
        val f = File(AppPaths.binDir.apply { mkdirs() }, "uname")
        val body = "#!/system/bin/sh\nif [ \"\$1\" = \"-o\" ]; then echo Android; else exec /system/bin/uname \"\$@\"; fi\n"
        if (!f.exists() || f.readText() != body) f.writeText(body)
        f.setExecutable(true, false)
        return AppPaths.binDir.path + ":" + (System.getenv("PATH") ?: "/system/bin:/system/xbin")
    }

    val coreProtectConfig get() = File(AppPaths.pluginsDir, "CoreProtect/config.yml")

    /**
     * CoreProtect 25 guarda su historial con DuckDB, que no existe para Android: el plugin encendía pero no guardaba
     * ni contestaba nada. Con SQLite sí funciona.
     */
    fun apply(): List<String> {
        if (!com.lalocf.cubehost.tools.Protection.coreprotect) return emptyList()
        val f = coreProtectConfig
        if (!f.exists()) {
            f.parentFile?.mkdirs()
            f.writeText("database-type: sqlite\n")
            return listOf("CoreProtect usará SQLite (DuckDB no funciona en Android)")
        }
        val type = YamlPatch.get(f, "database-type")?.lowercase()
        if (type == "duckdb") {
            if (!YamlPatch.set(f, "database-type", "sqlite")) return emptyList()
            File(f.parentFile, "database.duckdb").delete()
            return listOf("CoreProtect pasó de DuckDB a SQLite para que funcione en Android")
        }
        return emptyList()
    }
}
