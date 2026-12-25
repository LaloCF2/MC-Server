package com.lalocf.cubehost.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.Fmt
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.tools.Content
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.launch

/** Webs, terrenos (datapacks) y texturas de Bedrock. */
@Composable
fun ContentScreen(onBack: () -> Unit, onOpenUrl: (String, String, String?) -> Unit, initialTab: Int = 0) {
    var tab by remember { mutableIntStateOf(initialTab) }
    LaunchedEffect(Unit) { Content.refresh(); Content.loadSites() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Webs y contenido", subtitle = "Mapa de la semilla, terrenos nuevos, texturas y tus webs", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SegmentedTabs(listOf("Webs", "Terrenos", "Texturas"), tab, { tab = it })
            when (tab) {
                0 -> SitesTab(onOpenUrl)
                1 -> TerrainsTab()
                else -> TexturesTab(onOpenUrl)
            }
        }
    }
}

@Composable
private fun SitesTab(onOpenUrl: (String, String, String?) -> Unit) {
    val customs by Content.customSites.collectAsState()
    var editing by remember { mutableStateOf<Content.Site?>(null) }
    var adding by remember { mutableStateOf(false) }
    var seed by remember { mutableStateOf<String?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { seed = Content.seed() }

    fun open(site: Content.Site, outside: Boolean = false) {
        AppScope.launch {
            val url = Content.expand(site.url)
            val forSeed = site.group == "Tu mundo" || site.url.contains("{seed}")
            if (forSeed && seed.isNullOrBlank()) UiBus.toast("No se encontró la semilla: enciende el servidor una vez para crear el mundo")
            if (forSeed && !seed.isNullOrBlank()) copyText(ctx, seed!!, "Semilla")
            if (outside) runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
            else onOpenUrl(url, site.name, if (forSeed) seed else null)
        }
    }

    GlassCard(Modifier.enterAnim(0)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.Grass, Palette.Ok)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Semilla de tu mundo", style = MaterialTheme.typography.titleSmall)
                Text(seed ?: "Sin mundo todavía", style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            }
            seed?.let { s ->
                IconButton({ copyText(ctx, s, "Semilla"); UiBus.toast("Semilla copiada") }) { Icon(Icons.Rounded.ContentCopy, "Copiar") }
            }
        }
        Text(
            "Las webs de \"Tu mundo\" se abren con tu semilla puesta y además se copia: si una web no la toma sola, pégala en su casilla. " +
                "Si una web no responde dentro de la app, usa el botón de Chrome. Lo que descargues en el navegador se instala solo donde va.",
            style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 6.dp),
        )
    }

    val groups = (customs + Content.BUILTIN_SITES).groupBy { it.group }
    var i = 1
    groups.forEach { (group, sites) ->
        GlassCard(Modifier.enterAnim(i++)) {
            Text(group, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            sites.forEach { site ->
                Row(
                    Modifier.fillMaxWidth().clickable { open(site) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBadge(GameIcons.of(site.icon), if (site.custom) MaterialTheme.colorScheme.primary else Palette.Info, 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(site.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(site.desc.ifBlank { site.url }, style = MaterialTheme.typography.labelSmall, color = Palette.TextDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton({ open(site, outside = true) }) { Icon(Icons.Rounded.OpenInBrowser, "Abrir en Chrome", tint = Palette.TextDim) }
                    if (site.custom) IconButton({ editing = site }) { Icon(Icons.Rounded.Edit, "Editar", tint = Palette.TextDim) }
                }
            }
        }
    }
    GradientButton("Agregar mi web", Icons.Rounded.AddLink, { adding = true }, Modifier.fillMaxWidth())

    if (adding || editing != null) SiteDialog(editing, onDismiss = { adding = false; editing = null })
}

@Composable
private fun SiteDialog(site: Content.Site?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(site?.name ?: "") }
    var url by remember { mutableStateOf(site?.url ?: "https://") }
    var desc by remember { mutableStateOf(site?.desc ?: "") }
    var icon by remember { mutableStateOf(site?.icon ?: "Link") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.CardHi,
        title = { Text(if (site == null) "Agregar web" else "Editar web") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(url, { url = it.trim() }, label = { Text("Dirección (URL)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(desc, { desc = it.take(120) }, label = { Text("Para qué sirve (opcional)") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text("Icono", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
                ChipRow {
                    listOf("Link", "MapLegend", "StarFull", "Puzzle", "GamePad", "Television", "Toolbox", "Home", "Book", "Palette").forEach { e ->
                        SoftChip(icon == e, { icon = e }, { Icon(GameIcons.of(e), null, Modifier.size(20.dp)) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Puedes usar {seed} (semilla), {ip}, {port}, {bedrockport}, {version} y {world}. Por ejemplo: https://www.chunkbase.com/apps/village-finder#seed={seed}",
                    style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
                )
            }
        },
        confirmButton = {
            TextButton({
                if (name.isBlank() || url.length < 8) UiBus.toast("Pon nombre y dirección")
                else {
                    Content.saveSite(Content.Site(site?.id ?: ("w" + System.currentTimeMillis()), name.trim(), url, desc.trim(), icon, "Mis webs", true))
                    onDismiss()
                }
            }) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (site != null) TextButton({ Content.deleteSite(site.id); onDismiss() }) { Text("Borrar", color = Palette.Bad) }
                TextButton(onDismiss) { Text("Cancelar") }
            }
        },
    )
}

@Composable
private fun TerrainsTab() {
    val installed by Content.datapacks.collectAsState()
    var busy by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Content.SearchHit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    fun install(slug: String, name: String) {
        busy = slug
        AppScope.launch {
            try {
                UiBus.toast(Content.installDatapack(slug, name))
            } catch (e: Exception) {
                UiBus.toast(e.message ?: "Error")
            } finally {
                busy = null
            }
        }
    }

    GlassCard(Modifier.enterAnim(0)) {
        CardHeader(Icons.Rounded.Landscape, "Terrenos y estructuras", Palette.Ok, "Son datapacks: solo usan bloques normales, así que los de Bedrock los ven perfecto. Los terrenos cambian solo las zonas que todavía no se han explorado; " +
                "para verlos completos crea un mundo nuevo en Mundos.")
    }
    Content.TERRAINS.forEachIndexed { i, p ->
        GlassCard(Modifier.enterAnim(i + 1)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(GameIcons.of(p.icon), if (p.worldgen) Palette.Ok else Palette.Warn, 46.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall)
                        if (p.worldgen) {
                            Spacer(Modifier.width(6.dp)); Pill("Terreno", color = Palette.Bedrock)
                        }
                    }
                    Text(p.desc, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                }
                Spacer(Modifier.width(8.dp))
                when {
                    busy == p.slug -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Content.isInstalled(p.slug) -> Icon(Icons.Rounded.CheckCircle, "Instalado", tint = Palette.Ok)
                    else -> FilledTonalButton({ install(p.slug, p.name) }, enabled = busy == null) { Text("Poner") }
                }
            }
        }
    }

    GlassCard(Modifier.animateContentSize()) {
        CardTitle(Icons.Rounded.Search, "Buscar más en Modrinth", Palette.Info)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it }, label = { Text("Ej. castillos, biomas, recetas") }, singleLine = true, modifier = Modifier.weight(1f))
            IconButton({
                searching = true
                AppScope.launch {
                    results = runCatching { Content.searchDatapacks(query) }.getOrElse { UiBus.toast("Sin conexión"); emptyList() }
                    searching = false
                }
            }) { Icon(Icons.Rounded.Search, "Buscar") }
        }
        if (searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        results.forEach { h ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(h.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(h.desc, style = MaterialTheme.typography.labelSmall, color = Palette.TextDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (busy == h.slug) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                else TextButton({ install(h.slug, h.title) }, enabled = busy == null) { Text("Poner") }
            }
        }
    }

    WorldsCard()

    if (installed.isNotEmpty()) GlassCard {
        CardTitle(Icons.Rounded.Inventory2, "En el mundo \"${Content.levelName}\"", MaterialTheme.colorScheme.primary)
        installed.forEach { p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Fmt.bytes(p.size), style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
                }
                IconButton({ Content.delete(p) }) { Icon(Icons.Rounded.Delete, "Quitar", tint = Palette.Bad) }
            }
        }
    }
}

@Composable
private fun TexturesTab(onOpenUrl: (String, String, String?) -> Unit) {
    val packs by Content.geyserPacks.collectAsState()
    GlassCard(Modifier.enterAnim(0)) {
        CardHeader(Icons.Rounded.Palette, "Texturas para Bedrock", Palette.Bedrock, "Geyser manda estos paquetes (.mcpack) a los jugadores de Bedrock cuando entran: cambian cómo se ven los bloques, objetos o la interfaz. " +
                "Bájalos desde MCPEDL en el navegador y se instalan solos. Los addons que agregan mobs o bloques nuevos no funcionan, " +
                "porque el servidor es de Java.")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton("Buscar en MCPEDL", Icons.Rounded.TravelExplore, { onOpenUrl("https://mcpedl.com/category/texture-packs/", "MCPEDL", null) })
        }
    }
    if (packs.isEmpty()) {
        Text("Todavía no hay paquetes.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(4.dp))
    } else GlassCard {
        packs.forEach { p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Texture, null, tint = Palette.Bedrock)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Fmt.bytes(p.size), style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
                }
                IconButton({ Content.delete(p) }) { Icon(Icons.Rounded.Delete, "Quitar", tint = Palette.Bad) }
            }
        }
        Text("Reinicia el servidor después de agregar o quitar paquetes.", style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
    }
}

@Composable
private fun WorldsCard() {
    var worlds by remember { mutableStateOf(Content.worlds()) }
    var current by remember { mutableStateOf(Content.levelName) }
    var creating by remember { mutableStateOf(false) }
    GlassCard {
        CardHeader(Icons.Rounded.Public, "Tus mundos", Palette.Bedrock, "Puedes tener varios mundos y cambiar entre ellos (con el servidor apagado).")
        Spacer(Modifier.height(6.dp))
        (worlds + current).distinct().forEach { w ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(w, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = if (w == current) FontWeight.Bold else FontWeight.Normal)
                if (w == current) Pill("En uso", color = Palette.Ok)
                else TextButton({
                    runCatching { Content.switchTo(w); current = w; UiBus.toast("Ahora se usa \"$w\"") }.onFailure { UiBus.toast(it.message ?: "Error") }
                }) { Text("Usar") }
            }
        }
        Spacer(Modifier.height(6.dp))
        SoftButton("Mundo nuevo (con estos terrenos)", Icons.Rounded.AddCircle, { creating = true }, tint = Palette.Ok)
    }
    if (creating) {
        var name by remember { mutableStateOf("mundo_nuevo") }
        var seed by remember { mutableStateOf("") }
        var packs by remember { mutableStateOf(true) }
        var type by remember { mutableStateOf(Content.WORLD_TYPES[0].first) }
        AlertDialog(
            onDismissRequest = { creating = false },
            containerColor = Palette.CardHi,
            title = { Text("Mundo nuevo") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(name, { name = it.take(32) }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(seed, { seed = it.take(40) }, label = { Text("Semilla (vacío = al azar)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Content.WORLD_TYPES.forEach { (id, n, d) -> ToggleRow(n, d, Icons.Rounded.Public, type == id, { type = id }, Palette.Ok) }
                    SettingSwitch("Con los terrenos y datapacks", "Los del mundo actual", packs, { packs = it })
                }
            },
            confirmButton = {
                TextButton({
                    runCatching { UiBus.toast(Content.createWorld(name, seed, packs, type)) }.onFailure { UiBus.toast(it.message ?: "Error") }
                    worlds = Content.worlds(); current = Content.levelName; creating = false
                }) { Text("Crear") }
            },
            dismissButton = { TextButton({ creating = false }) { Text("Cancelar") } },
        )
    }
}
