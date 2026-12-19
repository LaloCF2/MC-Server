package com.lalocf.cubehost.tools

import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Rondas de la Arena PvP que la app vigila sola:
 * - Eliminación: al morir pasas a espectador; cuando queda uno, gana.
 * - Tiempo: una barra arriba con el tiempo que queda; al acabar, termina la ronda.
 * - Zona que se cierra: el borde se va haciendo chico.
 */
object Arena {
    data class Round(
        val elimination: Boolean, val minutes: Int, val shrink: Boolean, val prize: Boolean,
        val startedAt: Long = System.currentTimeMillis(), val alive: Int? = null, val winner: String? = null,
    )

    val round = MutableStateFlow<Round?>(null)
    private var job: Job? = null
    private fun send(c: String) = ServerManager.send(c, echo = false)

    fun start(elimination: Boolean, minutes: Int, shrink: Boolean, prize: Boolean, arenaSize: Int) {
        stop(silent = true)
        val r = Round(elimination, minutes, shrink, prize)
        round.value = r
        send("scoreboard objectives add cubehost_muertes deathCount {\"text\":\"☠ Muertes\",\"color\":\"red\"}")
        send("scoreboard players reset @a cubehost_muertes")
        if (minutes > 0) {
            send("bossbar add cubehost:ronda {\"text\":\"Tiempo de la ronda\",\"color\":\"gold\"}")
            send("bossbar set cubehost:ronda max ${minutes * 60}")
            send("bossbar set cubehost:ronda value ${minutes * 60}")
            send("bossbar set cubehost:ronda color yellow")
            send("bossbar set cubehost:ronda players @a")
            send("bossbar set cubehost:ronda visible true")
        }
        if (shrink && minutes > 0) send("worldborder set 8 ${minutes * 60}")
        else if (shrink) send("worldborder set 8 ${arenaSize * 3}")
        job = AppScope.launch {
            var tick = 0
            while (isActive) {
                delay(1000); tick++
                if (ServerManager.state.value != ServerState.RUNNING) { stop(silent = true); return@launch }
                val cur = round.value ?: return@launch
                val left = if (cur.minutes > 0) cur.minutes * 60 - ((System.currentTimeMillis() - cur.startedAt) / 1000).toInt() else Int.MAX_VALUE
                if (cur.minutes > 0) {
                    send("bossbar set cubehost:ronda value ${left.coerceAtLeast(0)}")
                    send("bossbar set cubehost:ronda name {\"text\":\"⏱ ${left.coerceAtLeast(0) / 60}:${"%02d".format(left.coerceAtLeast(0) % 60)}\",\"color\":\"gold\"}")
                    if (left == 60) send("title @a actionbar {\"text\":\"¡Queda 1 minuto!\",\"color\":\"red\"}")
                    if (left in 1..5) send("title @a title {\"text\":\"$left\",\"color\":\"red\"}")
                }
                if (cur.elimination) {
                    send("execute as @a[gamemode=!spectator,scores={cubehost_muertes=1..}] run gamemode spectator @s")
                    if (tick % 2 == 0) {
                        val out = ServerManager.sendAndCapture(listOf("execute if entity @a[gamemode=!spectator]"), 700)
                        val count = out.firstNotNullOfOrNull { Regex("""count:\s*(\d+)""").find(it)?.groupValues?.get(1)?.toIntOrNull() }
                            ?: if (out.any { it.contains("failed", true) }) 0 else null
                        if (count != null) round.value = cur.copy(alive = count)
                        if (count != null && count <= 1 && ServerManager.players.value.size > 1) {
                            finishWithWinner(cur); return@launch
                        }
                    }
                }
                if (left <= 0) {
                    send("title @a title {\"text\":\"¡Tiempo!\",\"color\":\"gold\"}")
                    if (cur.elimination) finishWithWinner(cur) else end()
                    return@launch
                }
            }
        }
    }

    private suspend fun finishWithWinner(cur: Round) {
        send("execute as @a[gamemode=!spectator] run title @a title [{\"selector\":\"@s\",\"color\":\"gold\"},{\"text\":\" ¡gana!\",\"color\":\"yellow\"}]")
        send("execute as @a[gamemode=!spectator] at @s run summon minecraft:firework_rocket ~ ~1 ~ {LifeTime:20}")
        if (cur.prize) send("give @a[gamemode=!spectator] minecraft:diamond 5")
        round.value = cur.copy(winner = "")
        delay(4000)
        end()
    }

    /** Termina la ronda: todos vuelven a jugar, se quitan barra y borde. */
    fun end() {
        job?.cancel(); job = null
        send("bossbar remove cubehost:ronda")
        send("gamemode survival @a[gamemode=spectator]")
        send("effect give @a minecraft:instant_health 1 20 true")
        if (round.value?.shrink == true) send("worldborder set 59999968")
        round.value = null
    }

    fun stop(silent: Boolean = false) {
        if (round.value == null && job == null) return
        job?.cancel(); job = null
        if (!silent) end() else round.value = null
    }
}
