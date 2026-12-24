package com.lalocf.cubehost.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.SportsMma
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.ui.Nav
import com.lalocf.cubehost.ui.Route
import com.lalocf.cubehost.ui.components.GlassCard
import com.lalocf.cubehost.ui.components.IconBadge
import com.lalocf.cubehost.ui.components.ScreenHeader
import com.lalocf.cubehost.ui.components.enterAnim
import com.lalocf.cubehost.ui.theme.Palette

private data class Tool(val title: String, val subtitle: String, val icon: ImageVector, val color: Color, val route: Route)

/** Todo lo que se puede hacer, agrupado por para qué sirve. */
@Composable
fun ToolsScreen(nav: Nav) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val groups = listOf(
        "Jugar" to listOf(
            Tool("Forja", "Encantamientos, kits y efectos", Icons.Rounded.Construction, Palette.Warn, Route.Forge()),
            Tool("Arena PvP", "Rondas, marcador y equipos", Icons.Rounded.SportsMma, Palette.Bad, Route.Pvp),
            Tool("Reglas del juego", "Inventario, día y noche, mobs", Icons.Rounded.SportsEsports, Palette.Ok, Route.GameRules),
            Tool("Comandos", "Escríbelos o elige de la lista", Icons.Rounded.Terminal, primary, Route.Commands),
        ),
        "Mundo" to listOf(
            Tool("Control del mundo", "Hora, clima, lugares y lag", Icons.Rounded.Landscape, Palette.Ok, Route.WorldControl),
            Tool("Mundos", "Cambiar, respaldar y exportar", Icons.Rounded.Public, Palette.Info, Route.Worlds),
            Tool("Webs y contenido", "Semilla, terrenos y texturas", Icons.Rounded.Language, Palette.Bedrock, Route.Content()),
            Tool("Convertidor", "Mundos de Java a Bedrock y al revés", Icons.Rounded.SwapHoriz, secondary, Route.Converter),
        ),
        "Amigos y seguridad" to listOf(
            Tool("Control a distancia", "Maneja tu servidor estés donde estés", Icons.Rounded.SettingsRemote, primary, Route.Remote),
            Tool("Chat", "Lee y escribe a los que juegan", com.lalocf.cubehost.ui.components.GameIcons.Chat, Palette.Ok, Route.Chat),
            Tool("Formas de jugar", "Wi-Fi, en línea, VPN y nombre", Icons.Rounded.Router, Palette.Info, Route.Network),
            Tool("Visitas", "Quién entró y cuánto jugó", com.lalocf.cubehost.ui.components.GameIcons.ClockOutline, Palette.Bedrock, Route.Visits),
            Tool("Protección", "Deshacer destrozos y terrenos", Icons.Rounded.Security, Palette.Ok, Route.Protection),
        ),
        "Servidor" to listOf(
            Tool("Ajustes", "Energía, RAM, Java y tema", Icons.Rounded.Settings, secondary, Route.Settings()),
            Tool("Propiedades", "Modo, dificultad y distancia", Icons.Rounded.Tune, primary, Route.Properties),
            Tool("Archivos", "Ver y editar configuraciones", Icons.Rounded.Folder, Palette.Warn, Route.Files),
            Tool("Diagnóstico", "Por qué no entran y cómo arreglarlo", Icons.Rounded.MedicalServices, Palette.Bad, Route.Diagnostics),
        ),
    )
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Más", subtitle = "Todo para administrar tu servidor")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val cols = (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / 210).coerceIn(2, 4)
            var n = 0
            // A distancia solo salen las que funcionan sin los archivos del servidor
            val far = com.lalocf.cubehost.remote.RemoteStore.state.collectAsState().value.using.isNotEmpty()
            val files = setOf("Mundos", "Webs y contenido", "Convertidor", "Formas de jugar", "Protección", "Propiedades", "Archivos", "Diagnóstico")
            groups.map { (name, tools) -> name to if (far) tools.filter { it.title !in files } else tools }.forEach { (name, tools) ->
                com.lalocf.cubehost.ui.components.SectionTitle(name)
                tools.chunked(cols).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { t ->
                            GlassCard(Modifier.weight(1f).height(142.dp).enterAnim(n++), onClick = { nav.push(t.route) }, padding = PaddingValues(14.dp)) {
                                IconBadge(t.icon, t.color, 44.dp)
                                Spacer(Modifier.weight(1f))
                                Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    t.subtitle, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp), onClick = { nav.push(Route.Help) }, padding = PaddingValues(14.dp)) {
                com.lalocf.cubehost.ui.components.CardHeader(Icons.AutoMirrored.Rounded.HelpOutline, "Ayuda", Palette.Info, "Soluciones a problemas comunes")
            }
            Text(
                "CubeHost • Hecho por LaloCF",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}
