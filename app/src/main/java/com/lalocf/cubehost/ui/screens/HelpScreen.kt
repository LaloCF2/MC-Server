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
        "Desde Bedrock 26.60 el juego entra por NetherNet (WebRTC) y Geyser necesita una librería especial para Android.\n" +
        "1) Ve a Más → Diagnóstico y toca \"Arreglar todo automáticamente\".\n" +
        "2) En la consola debe aparecer \"Built-in signaling started\". Si dice \"NetherNet will not start\", falta la librería WebRTC.\n" +
        "3) Deben estar en el mismo Wi-Fi (o en la misma VPN) y agregar el servidor con tu IP o nombre y el puerto 19132.\n" +
        "4) Si dice \"versión desactualizada\", actualiza Geyser o cambia a la versión más nueva de Minecraft.\n" +
        "5) Si el router bloquea, usa la Zona Wi-Fi del teléfono o el modo en línea (Más → Formas de jugar).",
    "¿Cómo pongo un nombre como lalocf.duckdns.org?" to
        "En Más → Formas de jugar → Nombre personalizado. Creas un nombre gratis en duckdns.org, pegas el token y la app mantiene la IP al día. Tus amigos escriben ese nombre en vez de los números.",
    "Android cierra el servidor (código 137 o 9)" to
        "Android 12+ mata procesos \"fantasma\". Quita la optimización de batería a CubeHost y en Opciones de desarrollador activa " +
        "\"Desactivar restricciones de procesos secundarios\". Si no existe esa opción, desde una PC ejecuta:\n" +
        "adb shell settings put global settings_enable_monitor_phantom_procs false",
    "¿Cuánta RAM le pongo?" to
        "Déjala en automático (Más → Ajustes → Energía y RAM): la app ya sabe cuánta le conviene a tu teléfono. " +
        "Más RAM no siempre es mejor: si Android se queda sin memoria, cierra el servidor.",
    "Hay lag o el teléfono se calienta" to
        "Elige el modo Fresco en Más → Ajustes → Energía y RAM: usa menos núcleos, menos mobs y menos distancia. " +
        "Deja prendido \\"Bajar el ritmo si se calienta\\" y \\"Pausar el mundo si no hay nadie\\". " +
        "También ayuda pregenerar el mundo con Chunky y tener el teléfono sin funda en un lugar fresco.",
    "Se queda en \\"Iniciando…\\" y no enciende" to
        "Abajo del estado dice qué está haciendo (cargando plugins, preparando el mundo…). La primera vez tarda más, sobre todo en teléfonos de 2 GB. " +
        "Si pasa mucho rato sin avanzar, la app lo cierra y lo intenta otra vez con menos memoria; si vuelve a fallar, se detiene y te dice por qué en Consola → Problemas. " +
        "Cerrar otras apps antes de encender ayuda mucho.",
    "¿Cómo sé qué error tiene el servidor?" to
        "Consola → Problemas. Cada error sale explicado: qué pasa, qué hacer, en qué línea está y cuántas veces se repitió. " +
        "\\"Ver en la consola\\" te lleva a esa línea.",
    "CoreProtect no contesta o dice que no hay nada" to
        "Reinicia el servidor una vez: la app lo cambia de DuckDB (que no funciona en Android) a SQLite. Solo guarda lo que pasa desde ese momento. " +
        "Puedes elegir también a jugadores que ya no están conectados.",
    "Jugar con amigos que no están en mi casa" to
        "Lo más fácil es una VPN gratuita como Tailscale o ZeroTier: todos la instalan y usan la IP de la VPN. Abrir puertos del router también sirve, pero muchas compañías usan CG-NAT y no funciona.",
    "¿Cómo se actualizan Geyser, Floodgate y Paper?" to
        "La app revisa cada 6 horas. Si está activada la descarga automática, baja las nuevas versiones y las aplica la próxima vez que arranques el servidor. También puedes hacerlo a mano en Plugins → Actualizaciones.",
    "¿Puedo poner mi mundo de un solo jugador?" to
        "Sí. Si es de Java: comprime la carpeta del mundo en .zip y usa Mundos → Importar. Si es de Bedrock: expórtalo como .mcworld y usa Más → Convertidor " +
        "para pasarlo a Java; luego toca \"Usar en el servidor\".",
    "Un jugador sale sin skin (Steve o Alex) o sin accesorios" to
        "1) En Jugadores toca \"Arreglar skins\" y deja \"Skins con accesorios\" en \"Todas\". Reinicia el servidor.\n" +
        "2) Así los de Bedrock se ven entre ellos con su skin tal cual, incluso las del Creador de personajes con ropa y accesorios.\n" +
        "3) Toca al jugador → Skin para ver la que eligió y la que le llegó. \"Recargar\" la vuelve a mandar.\n" +
        "4) Si alguien cambia de skin, que salga y vuelva a entrar. Los de Java solo pueden ver una versión plana.",
    "¿Cómo convierto un mundo de Java a Bedrock (o al revés)?" to
        "Más → Convertidor. Elige el mundo del servidor o un archivo .mcworld/.zip, la edición y la versión, y toca Convertir. " +
        "Para jugarlo en el servidor deja \"Igual que tu servidor\": un mundo de una versión más nueva que el servidor se pierde (Paper borra el terreno y crea uno nuevo). " +
        "Siempre se trabaja sobre una copia, el original no se toca. El resultado lo guardas como .mcworld (Bedrock) o .zip (Java).",
    "Mi mundo convertido salió vacío o como nuevo" to
        "Pasa cuando se convierte a una versión de Java más nueva que la del servidor. Conviértelo otra vez dejando \"Igual que tu servidor\" y usa \"Usar en el servidor\". " +
        "Al entrar apareces en el spawn: en la tarjeta del mundo convertido está la posición donde estabas en Bedrock y un botón para llevar a todos ahí.",
    "¿Puedo poner Protección 1000 o Filo 1000?" to
        "Minecraft guarda los encantamientos hasta el nivel 255, así que ese es el máximo (Filo 255 ya mata de un golpe). La protección deja de subir al 80%; " +
        "para armaduras casi inmortales usa en la Forja los poderes \"Armadura\" y \"Vida extra\".",
    "¿Cómo veo el mapa de mi mundo?" to
        "Más → Webs y contenido → \"Mapa de la semilla\": abre Chunkbase con tu semilla puesta (biomas, aldeas, templos, fortalezas). " +
            "Para ver lo construido en vivo instala squaremap (Plugins → Populares) y abre \"Mapa en vivo del servidor\".",
    "¿Puedo agregar terrenos, mapas, texturas o addons?" to
        "Sí: Más → Webs y contenido. Terrenos y estructuras (datapacks) se ponen con un toque. En el navegador, lo que bajes se reconoce solo: " +
            "plugins, mundos de Java o Bedrock, datapacks y texturas de Bedrock (.mcpack). Los addons de Bedrock que agregan mobs o bloques nuevos no funcionan " +
            "porque el servidor es de Java; de un .mcaddon se usan solo las texturas.",
    "¿Puedo poner mis propias webs?" to
        "Sí: Webs y contenido → \"Agregar mi web\". Puedes usar {seed}, {ip}, {port}, {version} y {world} en la dirección y la app los cambia por los datos de tu servidor.",
    "¿Las descargas siguen si salgo de la app?" to
        "Sí. Mientras se descarga o instala algo sale una notificación con el progreso y la app sigue trabajando aunque la cierres o apagues la pantalla. " +
            "El servidor también sigue encendido en segundo plano con su propia notificación.",
    "En un celular dice \"Unrecognized VM option\" y no enciende" to
        "Algunos teléfonos (de 32 bits o con poca RAM) traen una Java más sencilla sin algunas opciones. La app ya pregunta a Java qué opciones tiene " +
            "y quita las que no conoce; si aun así falla, la quita sola y vuelve a intentar. En teléfonos de 2 GB deja la RAM en automático.",
    "¿Cómo juego en otro mundo?" to
        "Mundos → \"Jugar en este\" (con el servidor apagado). Puedes tener varios: crear uno nuevo, agregar uno desde un .zip, copiar o renombrar. " +
            "Los demás se quedan guardados.",
    "¿Cómo deshago lo que destruyó alguien?" to
        "Más → Protección → instala CoreProtect. Desde ese momento guarda todo. Para deshacer elige al jugador y el tiempo y toca \"Todo lo que hizo\". " +
            "También deshace explosiones de creeper, TNT y fuego.",
    "¿Cómo protegen sus casas los jugadores?" to
        "Instala GriefPrevention en Más → Protección. Cada jugador toca dos esquinas con una pala de oro y su terreno queda protegido; con /trust deja entrar a un amigo.",
    "¿Cómo actualizo CubeHost?" to
        "Ajustes → Acerca de → \"Buscar actualización de la app\". También te llega un aviso cuando sale una versión nueva. " +
            "Se descarga en segundo plano y al terminar tocas la notificación para instalarla encima (no se pierde nada).",
    "Play Protect dice que la app es dañina" to
        "CubeHost descarga Java y lo ejecuta, y eso a veces confunde a Play Protect. Toca \"Más detalles\" → \"Instalar de todas formas\". " +
        "En Ajustes → Play Protect está el SHA-256 de la APK y el formulario de Google para que la revisen.",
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
