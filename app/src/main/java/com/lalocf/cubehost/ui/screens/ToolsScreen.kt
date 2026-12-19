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
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

@Composable
fun ToolsScreen(nav: Nav) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tools = listOf(
        Tool("Comandos", "Escribe comandos o elige de la lista completa", Icons.Rounded.Terminal, primary, Route.Commands),
        Tool("Control del mundo", "Hora, clima, borde, velocidad y limpieza", Icons.Rounded.Landscape, Palette.Ok, Route.WorldControl),
        Tool("Protección", "Deshacer destrozos, terrenos, admin y anti-trampas", Icons.Rounded.Security, Palette.Ok, Route.Protection),
        Tool("Webs y contenido", "Mapa de la semilla, terrenos, texturas y tus webs", Icons.Rounded.Language, Palette.Info, Route.Content()),
        Tool("Forja", "Encantamientos hasta 255, kits y efectos", Icons.Rounded.Construction, Palette.Warn, Route.Forge()),
        Tool("Arena PvP", "Rondas, marcador, equipos y arena", Icons.Rounded.SportsMma, Palette.Bad, Route.Pvp),
        Tool("Convertidor", "Mundos de Java ⇄ Bedrock", Icons.Rounded.SwapHoriz, Palette.Bedrock, Route.Converter),
        Tool("Propiedades", "Modo de juego, dificultad, distancia…", Icons.Rounded.Tune, primary, Route.Properties),
        Tool("Mundos", "Respaldos, importar y exportar", Icons.Rounded.Public, Palette.Ok, Route.Worlds),
        Tool("Archivos", "Explorar y editar configuraciones", Icons.Rounded.Folder, Palette.Warn, Route.Files),
        Tool("Formas de jugar", "Wi-Fi, en línea, VPN y nombre propio", Icons.Rounded.Router, Palette.Bedrock, Route.Network),
        Tool("Diagnóstico", "Encuentra y arregla por qué no entran", Icons.Rounded.MedicalServices, Palette.Bad, Route.Diagnostics),
        Tool("Reglas del juego", "Inventario, ciclo de día, mobs…", Icons.Rounded.SportsEsports, Palette.Ok, Route.GameRules),
        Tool("Ajustes", "RAM, Java, versión y apariencia", Icons.Rounded.Settings, secondary, Route.Settings),
        Tool("Ayuda", "Soluciones a problemas comunes", Icons.AutoMirrored.Rounded.HelpOutline, Palette.Info, Route.Help),
    )
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Herramientas", subtitle = "Todo para administrar tu servidor")
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val cols = (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / 210).coerceIn(2, 4)
            tools.chunked(cols).forEachIndexed { row, pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEachIndexed { col, t ->
                        GlassCard(
                            Modifier.weight(1f).height(150.dp).enterAnim(row * cols + col),
                            onClick = { nav.push(t.route) },
                            padding = PaddingValues(16.dp),
                        ) {
                            IconBadge(t.icon, t.color, 46.dp)
                            Spacer(Modifier.weight(1f))
                            Text(t.title, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                t.subtitle, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    repeat(cols - pair.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "CubeHost • Hecho por LaloCF",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}
