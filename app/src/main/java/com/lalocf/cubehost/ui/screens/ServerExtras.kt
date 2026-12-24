package com.lalocf.cubehost.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.PowerProfile
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.GeyserConfig
import com.lalocf.cubehost.server.PropertiesFile
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.YamlPatch
import com.lalocf.cubehost.tools.Automations
import com.lalocf.cubehost.tools.FineTune
import com.lalocf.cubehost.tools.ItemForge
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.theme.Palette
import java.io.File

private fun later() { if (ServerManager.isActive) UiBus.toast("Se aplica al reiniciar el servidor") }

// ---------------- Textos con colores de Minecraft ----------------

private val COLORS = listOf(
    'f' to Color(0xFFF5F5F5), '6' to Color(0xFFFFAA00), 'e' to Color(0xFFF2D94E), 'a' to Color(0xFF55DD55), 'b' to Color(0xFF45D3E6), '9' to Color(0xFF6B78FF),
    'd' to Color(0xFFFF6BFF), '5' to Color(0xFFB45AE0), 'c' to Color(0xFFFF5F5F), '4' to Color(0xFFC03030), '7' to Color(0xFFAAAAAA), '0' to Color(0xFF404040),
)

/** "&6Hola" se ve dorado, como saldrá en el juego. */
fun paintText(s: String): AnnotatedString = buildAnnotatedString {
    var color = Color.Unspecified; var bold = false; var italic = false; var i = 0
    val run = StringBuilder()
    fun flush() {
        if (run.isEmpty()) return
        withStyle(SpanStyle(color = color, fontWeight = if (bold) FontWeight.Bold else null, fontStyle = if (italic) FontStyle.Italic else null)) { append(run.toString()) }
        run.clear()
    }
    while (i < s.length) {
        val k = s.getOrNull(i + 1)?.lowercaseChar()
        if ((s[i] == '&' || s[i] == '§') && k != null && k in "0123456789abcdefklmnor") {
            flush()
            when (k) {
                'l' -> bold = true
                'o' -> italic = true
                'r' -> { color = Color.Unspecified; bold = false; italic = false }
                else -> COLORS.firstOrNull { it.first == k }?.let { color = it.second; bold = false; italic = false }
            }
            i += 2
        } else { run.append(s[i]); i++ }
    }
    flush()
}

@Composable
private fun ColorField(label: String, text: String, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(paintText(text.ifBlank { label }), Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Terminal).padding(12.dp))
        OutlinedTextField(text, onChange, Modifier.fillMaxWidth().padding(top = 6.dp), label = { Text(label) }, shape = RoundedCornerShape(14.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            COLORS.forEach { (k, c) -> Box(Modifier.size(30.dp).clip(CircleShape).background(c).border(1.dp, Palette.Edge.copy(alpha = 0.3f), CircleShape).clickable { onChange("$text&$k") }) }
            IconButton({ onChange("$text&l") }) { Icon(Icons.Rounded.FormatBold, "Negrita") }
            IconButton({ onChange("$text&o") }) { Icon(Icons.Rounded.FormatItalic, "Cursiva") }
        }
    }
}

@Composable
private fun TextLines(items: List<String>, hint: String, colors: Boolean, onChange: (List<String>) -> Unit) {
    var new by remember { mutableStateOf("") }
    fun add() { val t = new.trim(); if (t.isNotEmpty() && t !in items) { onChange(items + t); new = "" } }
    items.forEach { t ->
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (colors) Text(paintText(t), Modifier.weight(1f)) else Text(t, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, fontFamily = com.lalocf.cubehost.ui.theme.Mono)
            IconButton({ onChange(items - t) }) { Icon(Icons.Rounded.Close, "Quitar", tint = Palette.Bad) }
        }
    }
    OutlinedTextField(
        new, { new = it }, Modifier.fillMaxWidth().padding(vertical = 4.dp), label = { Text(hint) }, singleLine = true, shape = RoundedCornerShape(14.dp),
        trailingIcon = { IconButton({ add() }, enabled = new.isNotBlank()) { Icon(Icons.Rounded.AddCircle, "Agregar", tint = if (new.isNotBlank()) MaterialTheme.colorScheme.primary else Palette.TextDim) } },
    )
}

@Composable
private fun EveryRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, value: Int, options: List<Int>, unit: String, onChange: (Int) -> Unit) {
    ToggleRow(title, if (value == 0) subtitle else "Cada $value $unit", icon, value > 0, { onChange(if (it) options[1] else 0) }, tint) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { o -> SoftChip(value == o, { onChange(o) }, { Text("$o $unit") }, tint = tint) }
        }
    }
}

// ---------------- Automático ----------------

@Composable
fun AutomationSection() {
    LaunchedEffect(Unit) { Automations.load() }
    val p by Automations.plan.collectAsState()
    val custom by ItemForge.customKits.collectAsState()
    val up = Automations::update
    val card = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
    SectionTitle("Cuando alguien entra")
    GlassCard(Modifier.fillMaxWidth(), padding = card) {
        SettingSwitch("Saludar al entrar", "Usa {jugador} para poner su nombre", p.welcome, { v -> up { it.copy(welcome = v) } }, Icons.Rounded.WavingHand)
        AnimatedVisibility(p.welcome) { ColorField("Mensaje", p.welcomeText) { t -> up { it.copy(welcomeText = t) } } }
        SettingSwitch("Regalo la primera vez", "Se da una sola vez a cada jugador", p.kit, { v -> up { it.copy(kit = v) } }, Icons.Rounded.CardGiftcard)
        AnimatedVisibility(p.kit) {
            Column {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (ItemForge.BUILTIN_KITS + custom).forEach { k -> SoftChip(p.kitId == k.id, { up { it.copy(kitId = k.id) } }, { Text(k.name) }) }
                }
                if (p.given.isNotEmpty()) TextButton({ up { it.copy(given = emptyList()) }; UiBus.toast("Se da otra vez al entrar") }) { Text("Volver a darlo a todos (${p.given.size} ya lo tienen)") }
            }
        }
    }
    SectionTitle("Cada cierto tiempo")
    GlassCard(Modifier.fillMaxWidth(), padding = card) {
        EveryRow("Limpiar el suelo", "Quita objetos tirados. Avisa 30 s antes", Icons.Rounded.CleaningServices, Palette.Info, p.cleanMin, listOf(5, 10, 15, 30, 60), "min") { v -> up { it.copy(cleanMin = v) } }
        EveryRow("Guardar el mundo", "Además del guardado normal", Icons.Rounded.Save, Palette.Ok, p.saveMin, listOf(5, 10, 15, 30), "min") { v -> up { it.copy(saveMin = v) } }
        EveryRow("Reiniciar el servidor", "Libera RAM. Avisa 5 minutos antes", Icons.Rounded.RestartAlt, Palette.Warn, p.restartHours, listOf(3, 6, 12, 24), "h") { v -> up { it.copy(restartHours = v) } }
        EveryRow("Mandar anuncios", "Salen por turnos en el chat", Icons.Rounded.Campaign, Palette.Bedrock, p.newsMin, listOf(5, 10, 15, 30, 60), "min") { v -> up { it.copy(newsMin = v) } }
        AnimatedVisibility(p.newsMin > 0) { Column { TextLines(p.news, "Nuevo anuncio", true) { l -> up { it.copy(news = l) } } } }
    }
    SectionTitle("Comandos al encender")
    GlassCard(Modifier.fillMaxWidth(), padding = card) { TextLines(p.onStart, "Por ejemplo: weather clear", false) { l -> up { it.copy(onStart = l) } } }
    SectionTitle("Comandos al entrar alguien")
    GlassCard(Modifier.fillMaxWidth(), padding = card) { TextLines(p.onJoin, "Por ejemplo: effect give {jugador} regeneration 10 1", false) { l -> up { it.copy(onJoin = l) } } }
}

// ---------------- Nombre e icono ----------------

@Composable
fun LookSection() {
    val ctx = LocalContext.current
    val iconFile = File(AppPaths.serverDir, "server-icon.png")
    val motd = remember { (PropertiesFile()["motd"] ?: "§aServidor de CubeHost").replace('§', '&').split('\n') }
    var one by remember { mutableStateOf(motd.first()) }
    var two by remember { mutableStateOf(motd.getOrElse(1) { "" }) }
    var bedrock by remember { mutableStateOf(YamlPatch.get(GeyserConfig.file, "gameplay.server-name").orEmpty()) }
    var icon by remember { mutableStateOf(runCatching { BitmapFactory.decodeFile(iconFile.path) }.getOrNull()) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching {
            val b = ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) }
            val s = minOf(b.width, b.height)
            // Minecraft pide exactamente 64×64
            val r = Bitmap.createScaledBitmap(Bitmap.createBitmap(b, (b.width - s) / 2, (b.height - s) / 2, s, s), 64, 64, true)
            iconFile.parentFile?.mkdirs(); iconFile.outputStream().use { r.compress(Bitmap.CompressFormat.PNG, 100, it) }
            icon = r; UiBus.toast("Icono puesto"); later()
        }.onFailure { UiBus.toast("No se pudo abrir esa imagen") }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        CardHeader(Icons.Rounded.Visibility, "Así se ve en Java", MaterialTheme.colorScheme.primary, "Toca el cuadro para elegir una imagen")
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.Terminal).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)).background(Palette.Edge.copy(alpha = 0.1f)).clickable { pick.launch("image/*") }, contentAlignment = Alignment.Center) {
                icon?.let { Image(it.asImageBitmap(), "Icono", Modifier.fillMaxSize(), filterQuality = FilterQuality.None) } ?: Icon(Icons.Rounded.AddPhotoAlternate, "Elegir icono", tint = Palette.TextDim)
            }
            Spacer(Modifier.width(12.dp))
            Column { Text("Servidor de Minecraft", style = MaterialTheme.typography.titleSmall); Text(paintText(one), maxLines = 1); Text(paintText(two), maxLines = 1) }
        }
        if (icon != null) TextButton({ iconFile.delete(); icon = null }) { Text("Quitar icono", color = Palette.Bad) }
        ColorField("Primera línea", one) { one = it }
        ColorField("Segunda línea (opcional)", two) { two = it }
        OutlinedTextField(bedrock, { bedrock = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Nombre en Bedrock") }, singleLine = true, shape = RoundedCornerShape(14.dp))
        Spacer(Modifier.height(12.dp))
        GradientButton("Guardar", Icons.Rounded.Check, {
            val p = PropertiesFile()
            if (!p.exists) UiBus.toast("Enciende el servidor una vez primero")
            else {
                p["motd"] = Automations.paint(one + if (two.isBlank()) "" else "\n$two"); p.save()
                val b = bedrock.replace("\"", "").trim()
                if (b.isNotEmpty()) listOf("gameplay.server-name", "bedrock.server-name", "motd.primary-motd", "bedrock.motd1").forEach { YamlPatch.set(GeyserConfig.file, it, "\"$b\"") }
                UiBus.toast(if (ServerManager.isActive) "Guardado. Se aplica al reiniciar" else "Guardado")
            }
        }, Modifier.fillMaxWidth())
    }
}

// ---------------- Ajuste fino ----------------

@Composable
fun FineSection() {
    LaunchedEffect(Unit) { Automations.load() }
    val f by Automations.fine.collectAsState()
    val tune = Automations::tune
    val p = PowerProfile.current
    val card = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
    GlassCard(Modifier.fillMaxWidth(), padding = card) {
        SettingSwitch("Ajustar a mano", "Apagado: lo decide el modo ${p.name}. Se aplica al volver a encender", f.on, { v ->
            tune { if (v) FineTune(true, p.viewDistance, p.simulationDistance, p.monsters, p.animals, p.spawnRange) else it.copy(on = false) }; later()
        }, Icons.Rounded.Tune)
    }
    AnimatedVisibility(f.on) {
        Column {
            SectionTitle("Distancias")
            GlassCard(Modifier.fillMaxWidth(), padding = card) {
                SettingSlider("Se ve hasta", "${f.view} chunks", f.view.toFloat(), 3f..16f, 12, { v -> tune { it.copy(view = v.toInt()) } }, subtitle = "Es lo que más pesa. Cada chunk son 16 bloques")
                SettingSlider("Se mueve hasta", "${f.sim} chunks", f.sim.toFloat(), 3f..12f, 8, { v -> tune { it.copy(sim = v.toInt()) } }, subtitle = "Donde crecen cultivos y se mueven los mobs")
            }
            SectionTitle("Mobs")
            GlassCard(Modifier.fillMaxWidth(), padding = card) {
                SettingSlider("Monstruos por mundo", "${f.monsters}", f.monsters.toFloat(), 0f..100f, 19, { v -> tune { it.copy(monsters = v.toInt()) } }, subtitle = "El juego original usa 70")
                SettingSlider("Animales por mundo", "${f.animals}", f.animals.toFloat(), 0f..30f, 29, { v -> tune { it.copy(animals = v.toInt()) } }, subtitle = "El juego original usa 10")
                SettingSlider("Qué tan lejos aparecen", "${f.range} chunks", f.range.toFloat(), 2f..8f, 5, { v -> tune { it.copy(range = v.toInt()) } }, subtitle = "Alrededor de cada jugador")
            }
        }
    }
}

// ---------------- Bedrock ----------------

private data class GeyserOption(val path: String, val title: String, val desc: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)
private val GEYSER = listOf(
    GeyserOption("gameplay.show-coordinates", "Coordenadas en pantalla", "Quien juega puede verlas", Icons.Rounded.MyLocation),
    GeyserOption("gameplay.emotes-enabled", "Gestos", "Los de Bedrock ven los gestos de los demás", Icons.Rounded.EmojiPeople),
    GeyserOption("gameplay.force-resource-packs", "Texturas obligatorias", "Para entrar hay que aceptar los paquetes", Icons.Rounded.Texture),
    GeyserOption("gameplay.xbox-achievements-enabled", "Logros de Xbox", "Se pueden ganar jugando aquí", Icons.Rounded.EmojiEvents),
    GeyserOption("gameplay.disable-bedrock-scaffolding", "Sin puentes rápidos", "Quita la ventaja de poner bloques al frente", Icons.Rounded.Block),
    GeyserOption("gameplay.nether-roof-workaround", "Construir sobre el techo del Nether", "Permite pasar del bloque 127", Icons.Rounded.VerticalAlignTop),
    GeyserOption("log-player-ip-addresses", "Guardar direcciones en la consola", "Apágalo si compartes capturas", Icons.Rounded.VisibilityOff),
)

@Composable
fun BedrockSection() {
    val f = GeyserConfig.file
    var values by remember { mutableStateOf(GEYSER.associate { it.path to YamlPatch.get(f, it.path) }) }
    if (values.values.all { it == null }) { EmptyState(Icons.Rounded.PhoneAndroid, "Todavía no existe", "Se crea la primera vez que enciendes el servidor con Geyser."); return }
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
        GEYSER.filter { values[it.path] != null }.forEach { o ->
            SettingSwitch(o.title, o.desc, values[o.path] == "true", { v -> YamlPatch.set(f, o.path, v.toString()); values = values + (o.path to v.toString()); later() }, o.icon)
        }
    }
}
