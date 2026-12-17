package com.lalocf.cubehost.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.ui.components.GlassCard
import com.lalocf.cubehost.ui.components.ScreenHeader
import com.lalocf.cubehost.ui.components.enterAnim

private val FAQ = listOf(
    "Mis amigos de Bedrock no pueden entrar" to
        "1) Revisa en la consola que diga \"Started Geyser on\".\n" +
        "2) Deben estar en el mismo Wi-Fi que tu teléfono (o en la misma VPN).\n" +
        "3) En Minecraft Bedrock: Jugar → Servidores → Agregar servidor, con tu IP y el puerto 19132.\n" +
        "4) Si dice \"versión desactualizada\", actualiza Geyser en Plugins → Actualizaciones, o cambia a la versión más nueva de Minecraft.\n" +
        "5) Usa Conexión → Probar ahora: si Bedrock responde ahí pero no en otros celulares, el router está bloqueando (aislamiento AP o red de invitados).",
    "Android cierra el servidor (código 137 o 9)" to
        "Android 12+ mata procesos \"fantasma\". Quita la optimización de batería a CubeHost y en Opciones de desarrollador activa " +
        "\"Desactivar restricciones de procesos secundarios\". Si no existe esa opción, desde una PC ejecuta:\n" +
        "adb shell settings put global settings_enable_monitor_phantom_procs false",
    "¿Cuánta RAM le pongo?" to
        "Con 8 GB en el teléfono, entre 2.5 y 3.5 GB va bien para 5–8 amigos. Más RAM no siempre es mejor: el sistema y Minecraft (si juegas en el mismo teléfono) también necesitan memoria.",
    "Hay lag o el teléfono se calienta" to
        "Baja la distancia de visión a 4–6 en Propiedades (preset \"Ahorro\"). Instala Chunky y pre-genera el mundo con /chunky radius 1000 y /chunky start. Deja el teléfono cargando en un lugar fresco y sin funda.",
    "Jugar con amigos que no están en mi casa" to
        "Lo más fácil es una VPN gratuita como Tailscale o ZeroTier: todos la instalan y usan la IP de la VPN. Abrir puertos del router también sirve, pero muchas compañías usan CG-NAT y no funciona.",
    "¿Cómo se actualizan Geyser, Floodgate y Paper?" to
        "La app revisa cada 6 horas. Si está activada la descarga automática, baja las nuevas versiones y las aplica la próxima vez que arranques el servidor. También puedes hacerlo a mano en Plugins → Actualizaciones.",
    "¿Puedo poner mi mundo de un solo jugador?" to
        "Sí, si es de Java: comprime la carpeta del mundo en .zip y usa Mundos → Importar. Los mundos de Bedrock no son compatibles directamente con servidores Java.",
    "¿Por qué no está en Play Store?" to
        "Para ejecutar Java dentro de la app, Android exige que la app use una configuración antigua (igual que Termux). Por eso se instala como APK desde GitHub.",
)

@Composable
fun HelpScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Ayuda", subtitle = "Problemas comunes y cómo arreglarlos", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FAQ.forEachIndexed { i, (q, a) ->
                var open by remember { mutableStateOf(i == 0) }
                val rot by animateFloatAsState(if (open) 180f else 0f, label = "rot")
                GlassCard(Modifier.fillMaxWidth().enterAnim(i), onClick = { open = !open }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(q, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.ExpandMore, null, modifier = Modifier.rotate(rot))
                    }
                    AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                        Column {
                            Spacer(Modifier.height(10.dp))
                            Text(a, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
