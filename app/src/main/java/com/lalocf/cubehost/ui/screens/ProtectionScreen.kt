package com.lalocf.cubehost.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.PropertiesFile
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.tools.Protection
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.theme.Palette
import com.lalocf.cubehost.updates.Catalog
import com.lalocf.cubehost.updates.TaskState
import com.lalocf.cubehost.updates.UpdateRepository
import kotlinx.coroutines.launch

/** Protección del servidor: historial y deshacer, terrenos, admin, anti-trampas y contraseñas. */
@Composable
fun ProtectionScreen(onBack: () -> Unit) {
    val players by ServerManager.players.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    var installing by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    var confirm by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    var who by remember { mutableStateOf<String?>(null) }
    var time by remember { mutableStateOf("1h") }
    var askText by remember { mutableStateOf<Triple<String, String, (String) -> Unit>?>(null) }
    val onlineMode = remember { runCatching { PropertiesFile()["online-mode"] }.getOrNull() != "false" }
    LaunchedEffect(players) { if (who == null) who = players.firstOrNull()?.name }

    fun install(id: String) {
        val def = Catalog.find(id) ?: return
        installing = id
        AppScope.launch {
            when (val r = UpdateRepository.installPlugin(def)) {
                is TaskState.Failed -> UiBus.toast("No se pudo: ${r.message}")
                else -> UiBus.toast("${def.name} instalado. " + if (ServerManager.isActive) "Reinicia el servidor para usarlo." else "")
            }
            installing = null; refresh++
        }
    }

    fun look(title: String, vararg cmds: String) = CmdRunner.run(cmds.toList()) { out -> result = title to out }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Protección", subtitle = "Anti-destrozos, terrenos, admin y anti-trampas", onBack = onBack)
        key(refresh) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!onlineMode) GlassCard(highlight = Palette.Warn) {
                    Text("⚠️ Tu servidor acepta cuentas no originales", style = MaterialTheme.typography.titleSmall, color = Palette.Warn)
                    Text(
                        "Cualquiera en Java podría entrar con el nombre de un admin. Instala \"Contraseña al entrar (AuthMe)\" abajo.",
                        style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
                    )
                }

                GlassCard(Modifier.enterAnim(0)) {
                    CardTitle(Icons.Rounded.Security, "Herramientas", MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Protection.ITEMS.forEach { it ->
                        val ok = it.installed()
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(it.emoji, fontSize = 24.sp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(it.name, style = MaterialTheme.typography.bodyMedium)
                                Text(it.what, style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
                            }
                            Spacer(Modifier.width(6.dp))
                            when {
                                installing == it.id -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                                ok -> Icon(Icons.Rounded.CheckCircle, "Instalado", tint = Palette.Ok)
                                else -> FilledTonalButton({ install(it.id) }, enabled = installing == null) { Text("Instalar") }
                            }
                        }
                    }
                }

                if (players.isNotEmpty()) GlassCard(Modifier.enterAnim(1)) {
                    Text("Jugador", style = MaterialTheme.typography.labelLarge, color = Palette.TextDim)
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        players.forEach { p -> FilterChip(who == p.name, { who = p.name }, label = { Text(p.name) }) }
                    }
                }

                // ---------------- CoreProtect ----------------
                GlassCard(Modifier.enterAnim(2).animateContentSize()) {
                    CardTitle(Icons.Rounded.History, "Historial y deshacer", Palette.Info)
                    if (!Protection.coreprotect) {
                        Text("Instala CoreProtect arriba. Desde ese momento guarda todo lo que pasa en el mundo.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                    } else {
                        Text("¿De cuánto tiempo?", style = MaterialTheme.typography.labelLarge, color = Palette.TextDim, modifier = Modifier.padding(top = 6.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("10m" to "10 min", "1h" to "1 hora", "6h" to "6 horas", "1d" to "1 día", "3d" to "3 días", "7d" to "1 semana").forEach { (k, l) ->
                                FilterChip(time == k, { time = k }, label = { Text(l) })
                            }
                        }
                        ActionGroup("Revisar") {
                            SoftButton("Qué rompió ${who ?: "…"}", Icons.Rounded.Search, { who?.let { look("Lo que rompió $it", "co lookup u:$it t:$time a:-block") } ?: UiBus.toast("Elige un jugador") })
                            SoftButton("Qué puso ${who ?: "…"}", Icons.Rounded.AddBox, { who?.let { look("Lo que puso $it", "co lookup u:$it t:$time a:+block") } ?: UiBus.toast("Elige un jugador") })
                            SoftButton("Quién sacó de cofres", Icons.Rounded.Inventory2, { look("Cofres", "co lookup t:$time a:-container") }, tint = Palette.Warn)
                            SoftButton("Explosiones", Icons.Rounded.Whatshot, { look("Explosiones", "co lookup u:#creeper,#tnt t:$time") }, tint = Palette.Bad)
                            SoftButton("Chat", Icons.Rounded.Chat, { look("Chat", "co lookup t:$time a:chat") }, tint = Palette.TextDim)
                        }
                        ActionGroup("Deshacer (rollback)") {
                            SoftButton("Todo lo que hizo ${who ?: "…"}", Icons.Rounded.Undo, {
                                who?.let { confirm = "¿Deshacer todo lo que hizo $it en ese tiempo, en todo el mundo?" to listOf("co rollback u:$it t:$time r:#global") } ?: UiBus.toast("Elige un jugador")
                            }, tint = Palette.Warn)
                            SoftButton("Explosiones de creeper y TNT", Icons.Rounded.Undo, {
                                confirm = "¿Reconstruir lo que destruyeron creepers y TNT?" to listOf("co rollback u:#creeper t:$time r:#global", "co rollback u:#tnt t:$time r:#global")
                            }, tint = Palette.Warn)
                            SoftButton("Fuego", Icons.Rounded.LocalFireDepartment, { confirm = "¿Reconstruir lo que quemó el fuego?" to listOf("co rollback u:#fire t:$time r:#global") }, tint = Palette.Warn)
                            SoftButton("Volver a hacer (restore)", Icons.Rounded.Redo, {
                                who?.let { confirm = "¿Volver a poner lo que se deshizo de $it?" to listOf("co restore u:$it t:$time r:#global") } ?: UiBus.toast("Elige un jugador")
                            }, tint = Palette.Ok)
                            SoftButton("Cancelar el último deshacer", Icons.Rounded.SettingsBackupRestore, { confirm = "¿Cancelar el último deshacer?" to listOf("co undo") }, tint = Palette.TextDim)
                        }
                        Text("En el juego, un admin puede escribir /co i y tocar un bloque para ver quién lo puso o rompió.", style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
                    }
                }

                // ---------------- GriefPrevention ----------------
                GlassCard(Modifier.enterAnim(3).animateContentSize()) {
                    CardTitle(Icons.Rounded.House, "Terrenos protegidos", Palette.Ok)
                    if (!Protection.griefprevention) {
                        Text("Instala GriefPrevention arriba.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                    } else {
                        Text(
                            "Cómo lo usan los jugadores: con una pala de oro tocan dos esquinas y queda protegido. Con un palo ven sus terrenos. " +
                                "Para dejar entrar a un amigo: /trust nombre. Para quitarlo: /untrust nombre.",
                            style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 6.dp),
                        )
                        ActionGroup("") {
                            SoftButton("Pala de oro a todos", Icons.Rounded.Hardware, { CmdRunner.run(listOf("give @a minecraft:golden_shovel", "give @a minecraft:stick")) }, tint = Palette.Warn)
                            SoftButton("+1000 bloques a ${who ?: "…"}", Icons.Rounded.AddCircle, { who?.let { CmdRunner.run("adjustbonusclaimblocks $it 1000") } ?: UiBus.toast("Elige un jugador") }, tint = Palette.Ok)
                            SoftButton("Ver terrenos de ${who ?: "…"}", Icons.Rounded.List, { who?.let { look("Terrenos de $it", "claimslist $it") } ?: UiBus.toast("Elige un jugador") }, tint = Palette.Info)
                            SoftButton("Borrar terrenos de ${who ?: "…"}", Icons.Rounded.DeleteForever, {
                                who?.let { confirm = "¿Borrar todos los terrenos de $it?" to listOf("deleteallclaims $it") } ?: UiBus.toast("Elige un jugador")
                            }, tint = Palette.Bad)
                        }
                    }
                }

                // ---------------- EssentialsX ----------------
                GlassCard(Modifier.enterAnim(4)) {
                    CardTitle(Icons.Rounded.Handyman, "Comandos de admin", Palette.Warn)
                    if (!Protection.essentials) Text("Instala EssentialsX arriba.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                    else {
                        Text("Volar, modo dios, silenciar e invisible están en la ficha de cada jugador (Jugadores → tocar → Control).", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 6.dp))
                        ActionGroup("") {
                            SoftButton("Anuncio", Icons.Rounded.Campaign, { askText = Triple("Anuncio para todos", "Mensaje") { t -> CmdRunner.run("broadcast $t") } }, tint = Palette.Info)
                            SoftButton("Ver inventario de ${who ?: "…"}", Icons.Rounded.Inventory2, { who?.let { look("Inventario de $it", "data get entity $it Inventory") } })
                            SoftButton("Curar a todos", Icons.Rounded.Healing, { CmdRunner.run("heal *") }, tint = Palette.Ok)
                            SoftButton("Recargar EssentialsX", Icons.Rounded.Refresh, { CmdRunner.run("essentials reload") }, tint = Palette.TextDim)
                        }
                    }
                }

                // ---------------- AuthMe ----------------
                if (Protection.authme) GlassCard(Modifier.enterAnim(5)) {
                    CardTitle(Icons.Rounded.Key, "Contraseñas (AuthMe)", Palette.Bedrock)
                    Text("Los jugadores se registran solos con /register contraseña contraseña. Aquí puedes ayudarles:", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 6.dp))
                    ActionGroup("") {
                        SoftButton("Registrar a alguien", Icons.Rounded.PersonAdd, {
                            askText = Triple("Registrar", "nombre contraseña") { t -> CmdRunner.run("authme register $t") }
                        })
                        SoftButton("Cambiar contraseña", Icons.Rounded.Password, {
                            askText = Triple("Cambiar contraseña", "nombre contraseña_nueva") { t -> CmdRunner.run("authme password $t") }
                        }, tint = Palette.Warn)
                        SoftButton("Borrar registro", Icons.Rounded.PersonRemove, {
                            askText = Triple("Borrar registro", "nombre del jugador") { t -> CmdRunner.run("authme unregister $t") }
                        }, tint = Palette.Bad)
                    }
                }

                if (Protection.grim) GlassCard(Modifier.enterAnim(6)) {
                    CardTitle(Icons.Rounded.GppGood, "Anti-trampas (Grim)", Palette.Bad)
                    Text(
                        "Ya está protegiendo. Si castiga a alguien sin razón, revisa la consola. Un admin en el juego puede usar /grim alerts para ver los avisos.",
                        style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }

    result?.let { (title, lines) ->
        AlertDialog(
            onDismissRequest = { result = null }, containerColor = Palette.CardHi,
            title = { Text(title) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    if (lines.isEmpty()) Text("No hubo respuesta. ¿Está instalado y encendido?", color = Palette.TextDim)
                    lines.forEach { Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(vertical = 2.dp)) }
                }
            },
            confirmButton = { TextButton({ result = null }) { Text("Cerrar") } },
        )
    }
    confirm?.let { (text, cmds) ->
        ConfirmDialog("Confirmar", text, confirm = "Sí", danger = true, onConfirm = { CmdRunner.run(cmds) }, onDismiss = { confirm = null })
    }
    askText?.let { (title, label, action) ->
        InputDialog(title, label, onConfirm = { action(it.trim()); askText = null }, onDismiss = { askText = null })
    }
}
