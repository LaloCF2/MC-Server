package com.lalocf.cubehost.server

import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.tools.Content
import java.io.File

/**
 * Cuida que un encendido cortado no deje el mundo inservible.
 *
 * Paper guarda una ficha por dimensión (world_gen_settings.dat). Si Android cierra el servidor mientras se crea el mundo,
 * faltan algunas y Paper ya nunca lo puede abrir: "Encountered an unexpected exception".
 */
object WorldGuard {
    private val level get() = Content.levelName
    private val world get() = File(AppPaths.serverDir, level)
    private fun mark() = File(AppPaths.root, "creando-$level")
    private fun card(dim: String) = File(world, "dimensions/minecraft/$dim/data/minecraft/world_gen_settings.dat")

    /** ¿Alguien ya jugó en este mundo? */
    private fun played() = listOf("players/data", "playerdata").any { File(world, it).listFiles()?.isNotEmpty() == true }

    fun beforeStart(): String? {
        val there = File(world, "level.dat").exists() || File(world, "dimensions").exists()
        if (there && mark().exists() && !played()) {
            recreate(keep = false)
            return "El encendido anterior se cortó mientras se creaba el mundo: se crea otra vez desde cero."
        }
        if (!there) runCatching { mark().writeText("") }
        return null
    }

    /** Recién creado, el mundo vive en la memoria: se guarda de una vez y solo entonces cuenta como terminado. */
    suspend fun finished() {
        val m = mark()
        if (m.exists() && ServerManager.saveAllAndWait()) m.delete()
    }

    /** Paper dijo que le falta la ficha de una dimensión. */
    fun repair(): String {
        val main = card("overworld")
        if (played()) {
            if (!main.exists()) return "El mundo tiene partidas guardadas y le faltan archivos. No se tocó nada: si no enciende, restaura un respaldo en Mundos."
            listOf("the_nether", "the_end").map(::card).filter { !it.exists() }.forEach { it.parentFile?.mkdirs(); main.copyTo(it, overwrite = true) }
            return "Al mundo le faltaban archivos por un apagado a medias. Se repararon sin tocar lo que ya habían construido."
        }
        recreate(keep = true)
        runCatching { mark().writeText("") }
        return "El mundo quedó a medias en un encendido anterior y nadie había jugado en él. Se crea uno nuevo; el otro quedó como \"${level}_incompleto\"."
    }

    private fun recreate(keep: Boolean) {
        var old = File(AppPaths.serverDir, "${level}_incompleto")
        var i = 2
        while (old.exists()) old = File(AppPaths.serverDir, "${level}_incompleto${i++}")
        if (!world.renameTo(old)) return
        // Los terrenos y estructuras que se instalaron se conservan
        File(old, "datapacks").takeIf { it.isDirectory }?.copyRecursively(File(world, "datapacks"), overwrite = true)
        if (!keep) old.deleteRecursively()
    }
}
