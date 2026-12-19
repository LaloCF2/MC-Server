package com.lalocf.cubehost.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.tools.ItemForge
import com.lalocf.cubehost.tools.ItemForge.Attr
import com.lalocf.cubehost.tools.ItemForge.Forged
import com.lalocf.cubehost.tools.ItemForge.Fx
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.theme.Palette

/** A quién se le da: "@a" = todos. */
@Composable
fun TargetPicker(target: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val players by ServerManager.players.collectAsState()
    var typing by remember { mutableStateOf(false) }
    Column(modifier) {
        Text("¿A quién?", style = MaterialTheme.typography.labelLarge, color = Palette.TextDim)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(target == "@a", { onChange("@a") }, label = { Text("Todos") }, leadingIcon = { Icon(Icons.Rounded.Groups, null, Modifier.size(16.dp)) })
            players.forEach { p ->
                FilterChip(target == p.name, { onChange(p.name) }, label = { Text(p.name) }, leadingIcon = {
                    Icon(if (p.bedrock) Icons.Rounded.PhoneAndroid else Icons.Rounded.Computer, null, Modifier.size(16.dp))
                })
            }
            FilterChip(false, { typing = true }, label = { Text("Escribir…") }, leadingIcon = { Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp)) })
        }
        if (players.isEmpty()) {
            Text("No hay nadie conectado ahora: lo que des a \"Todos\" solo le llega a quien esté dentro.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 4.dp))
        } else if (target != "@a" && players.none { it.name == target }) {
            Text("Para: $target", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 4.dp))
        }
    }
    if (typing) InputDialog("¿A quién?", "Nombre del jugador (o @a, @r…)", initial = if (target == "@a") "" else target, onConfirm = { onChange(it.trim().ifEmpty { "@a" }); typing = false }, onDismiss = { typing = false })
}

@Composable
private fun NumberBox(value: Int, onChange: (Int) -> Unit, label: String, modifier: Modifier = Modifier, max: Int = Int.MAX_VALUE) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        text, { v -> text = v.filter(Char::isDigit).take(7); text.toIntOrNull()?.let { onChange(it.coerceIn(0, max)) } },
        label = { Text(label) }, singleLine = true, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
private fun DecimalBox(value: Double, onChange: (Double) -> Unit, label: String, modifier: Modifier = Modifier) {
    var text by remember { mutableStateOf(if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()) }
    OutlinedTextField(
        text, { v -> text = v.filter { it.isDigit() || it == '.' || it == '-' }.take(9); text.toDoubleOrNull()?.let(onChange) },
        label = { Text(label) }, singleLine = true, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

@Composable
fun CommandPreview(lines: List<String>) {
    Text(
        lines.joinToString("\n") { "/$it" },
        fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Palette.TextDim, maxLines = 6, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.Terminal).padding(10.dp).horizontalScroll(rememberScrollState()),
    )
}

@Composable
fun ForgeScreen(onBack: () -> Unit, initialTab: Int = 0) {
    var tab by remember { mutableIntStateOf(initialTab) }
    val preset by ItemForge.presetTarget.collectAsState()
    var target by remember { mutableStateOf(preset ?: "@a") }
    LaunchedEffect(Unit) { ItemForge.loadKits(); ItemForge.presetTarget.value = null }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Forja", subtitle = "Objetos, encantamientos sin límite, kits y efectos", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SegmentedTabs(listOf("Forjar", "Kits", "Efectos"), tab, { tab = it })
            GlassCard(Modifier.enterAnim(0)) { TargetPicker(target, { target = it }) }
            when (tab) {
                0 -> ForgeTab(target)
                1 -> KitsTab(target)
                else -> EffectsTab(target)
            }
        }
    }
}

// ----------------------------- Forjar -----------------------------

@Composable
private fun ForgeTab(target: String) {
    var kind by remember { mutableStateOf(ItemForge.Kind.WEAPON) }
    var item by remember { mutableStateOf("netherite_sword") }
    var count by remember { mutableIntStateOf(1) }
    val enchants = remember { mutableStateMapOf<String, Int>() }
    var allEnchants by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var color by remember { mutableStateOf("gold") }
    var unbreakable by remember { mutableStateOf(true) }
    var glint by remember { mutableStateOf(false) }
    val attrs = remember { mutableStateMapOf<String, Double>() }
    val effects = remember { mutableStateMapOf<String, Pair<Int, Int>>() } // nivel, segundos
    var typingItem by remember { mutableStateOf(false) }
    var bulkLevel by remember { mutableIntStateOf(255) }
    var saveKit by remember { mutableStateOf(false) }
    var lore1 by remember { mutableStateOf("") }
    var lore2 by remember { mutableStateOf("") }
    var hideEnch by remember { mutableStateOf(false) }
    var rarity by remember { mutableStateOf("") }
    var fireproof by remember { mutableStateOf(false) }
    var fullSet by remember { mutableStateOf(true) }

    val isPotion = item.contains("potion") || item == "tipped_arrow"
    val forged = Forged(
        item, count, enchants.toMap(), name, color, unbreakable, glint,
        attrs.map { (k, v) -> Attr(k, v) }, if (isPotion) effects.map { (k, v) -> Fx(k, v.first, v.second) } else emptyList(),
        lore = listOf(lore1, lore2).filter { it.isNotBlank() }, hideEnchants = hideEnch, rarity = rarity, fireproof = fireproof,
    )
    val set = if (fullSet) ItemForge.armorSet(item) else null
    val cmds = set?.map { piece -> ItemForge.give(target, forged.copy(item = piece)) } ?: listOf(ItemForge.give(target, forged))

    fun template(t: Forged, ench: Map<String, Int>, a: Map<String, Double> = emptyMap()) {
        item = t.item; kind = ItemForge.def(t.item)?.kind ?: kind; count = t.count
        enchants.clear(); enchants.putAll(ench); attrs.clear(); attrs.putAll(a)
        name = t.name; color = t.color; unbreakable = t.unbreakable; glint = t.glint
    }

    // ---------- Vista previa (como se ve en el juego) ----------
    GlassCard(Modifier.enterAnim(1), highlight = Palette.Bedrock) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text((ItemForge.def(item)?.kind ?: ItemForge.Kind.OTHER).emoji, fontSize = 38.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    forged.title + if (set != null) " (las 4 piezas)" else if (count > 1) " x$count" else "",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    color = if (name.isNotBlank()) colorOf(color) else if (enchants.isNotEmpty() || rarity == "rare") Palette.Info else if (rarity == "epic") Palette.Bedrock else Palette.Text,
                )
                val lines = ItemForge.tooltip(forged)
                if (lines.isEmpty()) Text("Sin encantamientos ni poderes todavía", style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
                lines.take(9).forEach { (k, t) ->
                    Text(
                        t, style = MaterialTheme.typography.labelMedium,
                        color = when (k) { "ench" -> Palette.TextDim; "attr" -> Palette.Info; "fx" -> Palette.Ok; "lore" -> Palette.Bedrock; else -> Palette.Warn },
                    )
                }
                if (lines.size > 9) Text("y ${lines.size - 9} más…", style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Plantillas rápidas", style = MaterialTheme.typography.labelLarge, color = Palette.TextDim)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AssistChip({ template(Forged("netherite_sword", 1, name = "Espada rota", color = "dark_red", unbreakable = true), mapOf("sharpness" to 255, "fire_aspect" to 10, "knockback" to 3, "looting" to 10, "sweeping_edge" to 10)) }, label = { Text("⚔️ Espada rota") })
            AssistChip({ template(Forged("bow", 1, name = "Arco de un tiro", color = "green", unbreakable = true), mapOf("power" to 255, "punch" to 3, "flame" to 1, "infinity" to 1)) }, label = { Text("🏹 Arco de un tiro") })
            AssistChip({ template(Forged("netherite_chestplate", 1, name = "Armadura rota", color = "dark_red", unbreakable = true), mapOf("protection" to 255, "thorns" to 10), mapOf("max_health" to 10.0)); fullSet = true }, label = { Text("🛡️ Armadura rota") })
            AssistChip({ template(Forged("netherite_pickaxe", 1, name = "Pico mágico", color = "aqua", unbreakable = true), mapOf("efficiency" to 255, "fortune" to 10)) }, label = { Text("⛏️ Pico mágico") })
            AssistChip({ template(Forged("trident", 1, name = "Tridente de rayos", color = "aqua", unbreakable = true), mapOf("impaling" to 100, "loyalty" to 5, "channeling" to 1)) }, label = { Text("🔱 Tridente") })
            AssistChip({ template(Forged("mace", 1, name = "Maza del trueno", color = "yellow", unbreakable = true), mapOf("density" to 100, "breach" to 10, "wind_burst" to 3)) }, label = { Text("🔨 Maza") })
            AssistChip({ template(Forged("stick", 1, name = "Palo legendario", color = "light_purple", glint = true), mapOf("knockback" to 10), mapOf("attack_damage" to 1000.0)) }, label = { Text("🪵 Palo de un golpe") })
            AssistChip({ template(Forged("elytra", 1, name = "Alas", color = "aqua", unbreakable = true), emptyMap()) }, label = { Text("🪽 Élitros irrompibles") })
        }
    }

    GlassCard(Modifier.enterAnim(1)) {
        CardTitle(Icons.Rounded.Inventory2, "1. El objeto", MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ItemForge.Kind.entries.forEach { k -> FilterChip(kind == k, { kind = k }, label = { Text("${k.emoji} ${k.label}") }) }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ItemForge.ITEMS.filter { it.kind == kind }.forEach { d ->
                FilterChip(item == d.id, { item = d.id; count = ItemForge.defaultCount(d.id) }, label = { Text(d.name) })
            }
            AssistChip({ typingItem = true }, label = { Text("Otro…") }, leadingIcon = { Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp)) })
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Elegido: ${ItemForge.name(item)}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            NumberBox(count, { count = it.coerceAtLeast(1) }, "Cantidad", Modifier.width(120.dp), max = 6400)
        }
        if (ItemForge.armorSet(item) != null) SettingSwitch("Dar las 4 piezas", "Casco, peto, pantalones y botas con lo mismo", fullSet, { fullSet = it }, icon = Icons.Rounded.Checkroom)
    }

    GlassCard(Modifier.enterAnim(2).animateContentSize()) {
        CardTitle(Icons.Rounded.AutoAwesome, "2. Encantamientos", Palette.Bedrock)
        Text(
            "Pon el nivel que quieras hasta ${ItemForge.MAX_LEVEL} (el máximo que guarda Minecraft) y junta todos los que quieras.",
            style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberBox(bulkLevel, { bulkLevel = it.coerceIn(1, ItemForge.MAX_LEVEL) }, "Nivel", Modifier.width(100.dp), max = ItemForge.MAX_LEVEL)
            SoftButton("Todos los que van", Icons.Rounded.DoneAll, {
                ItemForge.suggestedEnchants(item).forEach { e ->
                    // los que se pelean entre sí: se deja uno solo
                    if (e.id in setOf("smite", "bane_of_arthropods", "riptide", "silk_touch", "infinity", "frost_walker")) return@forEach
                    if (e.id.endsWith("_protection")) return@forEach
                    enchants[e.id] = if (e.max == 1) 1 else bulkLevel
                }
            })
            if (enchants.isNotEmpty()) TextButton({ enchants.clear() }) { Text("Quitar") }
        }
        Spacer(Modifier.height(8.dp))
        val list = if (allEnchants) ItemForge.ENCHANTS else ItemForge.suggestedEnchants(item).ifEmpty { ItemForge.ENCHANTS }
        list.forEach { e ->
            val lvl = enchants[e.id]
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(lvl != null, { on -> if (on) enchants[e.id] = if (e.max == 1) 1 else bulkLevel else enchants.remove(e.id) })
                Column(Modifier.weight(1f)) {
                    Text(e.name, style = MaterialTheme.typography.bodyMedium)
                    Text("Normal: hasta ${e.max}", style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
                }
                if (lvl != null) NumberBox(lvl, { enchants[e.id] = it.coerceIn(1, ItemForge.MAX_LEVEL) }, "Nivel", Modifier.width(96.dp), max = ItemForge.MAX_LEVEL)
            }
        }
        TextButton({ allEnchants = !allEnchants }) { Text(if (allEnchants) "Ver solo los de este objeto" else "Ver todos los encantamientos") }
        if (enchants["protection"] != null && (enchants["protection"] ?: 0) > 4) {
            Text(
                "Nota: la protección del juego llega a un máximo de 80% aunque pongas 255. Para ser casi inmortal, suma \"Armadura\" y \"Vida extra\" abajo.",
                style = MaterialTheme.typography.bodySmall, color = Palette.Warn,
            )
        }
    }

    if (isPotion) GlassCard(Modifier.enterAnim(3)) {
        CardTitle(Icons.Rounded.Science, "Efectos de la poción", Palette.Ok)
        Text("Nivel 1 = I. Segundos 0 = para siempre.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ItemForge.EFFECTS.forEach { (id, n) ->
                FilterChip(id in effects, { if (id in effects) effects.remove(id) else effects[id] = 2 to (if (id.startsWith("instant")) 1 else 60) }, label = { Text(n) })
            }
        }
        effects.keys.toList().forEach { id ->
            val (lv, sec) = effects[id] ?: return@forEach
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(ItemForge.effectName(id), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                NumberBox(lv, { effects[id] = it.coerceIn(1, 256) to sec }, "Nivel", Modifier.width(86.dp), max = 256)
                NumberBox(sec, { effects[id] = lv to it }, "Seg.", Modifier.width(86.dp))
            }
        }
    }

    GlassCard(Modifier.enterAnim(4).animateContentSize()) {
        CardTitle(Icons.Rounded.Bolt, "3. Poderes extra", Palette.Warn)
        Text("Se activan al tenerlo en la mano (armas) o puesto (armadura).", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
        ItemForge.ATTRS.forEach { a ->
            val v = attrs[a.id]
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(v != null, { on -> if (on) attrs[a.id] = a.defaultAmount else attrs.remove(a.id) })
                Column(Modifier.weight(1f)) {
                    Text(a.name, style = MaterialTheme.typography.bodyMedium)
                    Text(a.hint, style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
                }
                if (v != null) DecimalBox(v, { attrs[a.id] = it }, "Cantidad", Modifier.width(104.dp))
            }
        }
    }

    GlassCard(Modifier.enterAnim(5)) {
        CardTitle(Icons.Rounded.Sell, "4. Nombre y detalles", Palette.Info)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(name, { name = it.take(48) }, label = { Text("Nombre (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ItemForge.COLORS.forEach { (id, n) -> FilterChip(color == id, { color = id }, label = { Text(n) }) }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(lore1, { lore1 = it.take(60) }, label = { Text("Descripción (línea 1, opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(lore2, { lore2 = it.take(60) }, label = { Text("Descripción (línea 2, opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Text("Rareza (color del nombre si no le pones uno)", style = MaterialTheme.typography.labelLarge, color = Palette.TextDim)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ItemForge.RARITIES.forEach { (id, n) -> FilterChip(rarity == id, { rarity = id }, label = { Text(n) }) }
        }
        SettingSwitch("Irrompible", "Nunca se gasta", unbreakable, { unbreakable = it }, icon = Icons.Rounded.Shield)
        SettingSwitch("No se quema", "No se pierde en lava ni fuego", fireproof, { fireproof = it }, icon = Icons.Rounded.LocalFireDepartment)
        SettingSwitch("Brillo de encantado", "Brilla aunque no tenga encantamientos", glint, { glint = it }, icon = Icons.Rounded.AutoAwesome)
        SettingSwitch("Ocultar encantamientos", "Que nadie sepa qué tan rota está", hideEnch, { hideEnch = it }, icon = Icons.Rounded.VisibilityOff)
    }

    GlassCard(Modifier.enterAnim(6), highlight = MaterialTheme.colorScheme.primary) {
        Text("Se ejecutará:", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
        Spacer(Modifier.height(4.dp))
        CommandPreview(cmds)
        Spacer(Modifier.height(10.dp))
        GradientButton("Dar a ${if (target == "@a") "todos" else target}", Icons.Rounded.CardGiftcard, { CmdRunner.run(cmds) }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        ActionGroup("") {
            SoftButton("Encantar lo de su mano", Icons.Rounded.PanTool, {
                if (enchants.isEmpty()) UiBus.toast("Elige al menos un encantamiento")
                else CmdRunner.run(listOf(ItemForge.enchantHeld(target, enchants.toMap())))
            })
            SoftButton("Guardar en un kit", Icons.Rounded.Backpack, { saveKit = true }, tint = Palette.Ok)
        }
        if (!ItemForge.supported) Text("Tu servidor es muy viejo para la Forja (necesita 1.21 o más nuevo).", color = Palette.Warn, style = MaterialTheme.typography.bodySmall)
    }

    if (typingItem) InputDialog("Otro objeto", "Nombre en inglés (ej. diamond_hoe)", onConfirm = {
        val id = it.trim().lowercase().removePrefix("minecraft:").replace(' ', '_')
        if (id.isNotEmpty()) item = id
        typingItem = false
    }, onDismiss = { typingItem = false })

    if (saveKit) {
        val customs by ItemForge.customKits.collectAsState()
        InputDialog(
            "Guardar en un kit", "Nombre del kit", initial = customs.lastOrNull()?.name ?: "Mi kit",
            extra = {
                Text(
                    "Si ya existe un kit con ese nombre, el objeto se agrega a él.",
                    style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
                )
            },
            onConfirm = { n ->
                val kitName = n.trim().ifEmpty { "Mi kit" }
                val old = customs.firstOrNull { it.name.equals(kitName, true) }
                val newItems = set?.map { forged.copy(item = it) } ?: listOf(forged)
                val kit = old?.copy(items = old.items + newItems)
                    ?: ItemForge.Kit("k" + System.currentTimeMillis(), kitName, "🎒", "Hecho en la Forja", newItems, custom = true)
                ItemForge.saveKit(kit)
                UiBus.toast("Guardado en \"$kitName\" (${kit.items.size} objeto(s))")
                saveKit = false
            },
            onDismiss = { saveKit = false },
        )
    }
}

// ----------------------------- Kits -----------------------------

@Composable
private fun KitsTab(target: String) {
    val customs by ItemForge.customKits.collectAsState()
    var clearFirst by remember { mutableStateOf(true) }
    var deleting by remember { mutableStateOf<ItemForge.Kit?>(null) }
    var group by remember { mutableStateOf(if (customs.isNotEmpty()) "Míos" else "PvP") }
    var open by remember { mutableStateOf<String?>(null) }

    GlassCard(Modifier.enterAnim(1)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (listOf("Míos") + ItemForge.KIT_GROUPS).forEach { g ->
                val count = if (g == "Míos") customs.size else ItemForge.BUILTIN_KITS.count { it.group == g }
                FilterChip(group == g, { group = g }, label = { Text("$g ($count)") })
            }
        }
        SettingSwitch("Vaciar el inventario antes", "Para que todos empiecen igual", clearFirst, { clearFirst = it }, icon = Icons.Rounded.DeleteSweep)
    }
    val list = if (group == "Míos") customs else ItemForge.BUILTIN_KITS.filter { it.group == group }
    if (list.isEmpty()) Text(
        "Todavía no tienes kits. En \"Forjar\" arma un objeto y toca \"Guardar en un kit\".",
        style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(8.dp),
    )
    list.forEachIndexed { i, kit ->
        val expanded = open == kit.id
        GlassCard(Modifier.enterAnim(i + 2).animateContentSize(), onClick = { open = if (expanded) null else kit.id }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(kit.emoji, fontSize = 32.sp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(kit.name, style = MaterialTheme.typography.titleMedium)
                    Text(kit.desc, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                }
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = Palette.TextDim)
            }
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                kit.items.take(if (expanded) 99 else 4).forEach { f ->
                    Pill((ItemForge.def(f.item)?.kind?.emoji ?: "🎁") + " " + f.title + if (f.count > 1) " x${f.count}" else "", color = if (f.enchants.isNotEmpty()) Palette.Bedrock else Palette.Info)
                }
                if (!expanded && kit.items.size > 4) Pill("+${kit.items.size - 4}", color = Palette.TextDim)
                kit.effects.forEach { Pill("✨ ${ItemForge.effectName(it.id)} ${ItemForge.roman(it.level)}", color = Palette.Ok) }
            }
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                kit.items.forEach { f ->
                    val lines = ItemForge.tooltip(f)
                    if (lines.isNotEmpty()) Text("${f.title}: " + lines.joinToString(" · ") { it.second }, style = MaterialTheme.typography.labelSmall, color = Palette.TextDim, modifier = Modifier.padding(vertical = 2.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                GradientButton(
                    "Dar a ${if (target == "@a") "todos" else target}", Icons.Rounded.CardGiftcard,
                    { CmdRunner.run(ItemForge.kitCommands(target, kit, clearFirst)) }, Modifier.weight(1f),
                )
                if (!kit.custom) IconButton({
                    ItemForge.saveKit(kit.copy(id = "k" + System.currentTimeMillis(), name = kit.name + " (mío)", custom = true))
                    UiBus.toast("Copiado a \"Míos\": ahí puedes agregarle cosas desde Forjar")
                }) { Icon(Icons.Rounded.ContentCopy, "Copiar a mis kits", tint = Palette.TextDim) }
                if (kit.custom) IconButton({ deleting = kit }) { Icon(Icons.Rounded.Delete, "Borrar", tint = Palette.Bad) }
            }
        }
    }
    deleting?.let { k ->
        ConfirmDialog("Borrar kit", "¿Borrar \"${k.name}\"?", confirm = "Borrar", danger = true, onConfirm = { ItemForge.deleteKit(k.id) }, onDismiss = { deleting = null })
    }
}

// ----------------------------- Efectos -----------------------------

private val GOOD = setOf(
    "speed", "strength", "resistance", "regeneration", "health_boost", "absorption", "fire_resistance", "jump_boost", "haste", "night_vision",
    "invisibility", "water_breathing", "slow_falling", "saturation", "instant_health", "luck", "dolphins_grace", "conduit_power", "hero_of_the_village", "glowing",
)

@Composable
private fun EffectsTab(target: String) {
    val chosen = remember { mutableStateMapOf<String, Int>() } // nivel
    var seconds by remember { mutableIntStateOf(300) }
    var forever by remember { mutableStateOf(false) }
    var hide by remember { mutableStateOf(false) }
    var filter by remember { mutableIntStateOf(0) }

    val presets = listOf(
        Triple("🦸 Superpoderes", "Rápido, fuerte, salta alto y se cura solo", listOf(Fx("speed", 3, 0), Fx("strength", 5, 0), Fx("resistance", 3, 0), Fx("regeneration", 3, 0), Fx("jump_boost", 3, 0), Fx("night_vision", 1, 0))),
        Triple("🛡️ Invencible", "Resistencia V: no recibe daño", listOf(Fx("resistance", 5, 0), Fx("fire_resistance", 1, 0), Fx("water_breathing", 1, 0))),
        Triple("❤️ Curar todo", "Vida y hambre llenas", listOf(Fx("instant_health", 10, 1), Fx("saturation", 10, 1))),
        Triple("🏃 Velocista", "Corre como rayo", listOf(Fx("speed", 6, 120), Fx("jump_boost", 2, 120))),
        Triple("🐬 Pez", "Vive bajo el agua y nada rapidísimo", listOf(Fx("water_breathing", 1, 0), Fx("dolphins_grace", 1, 0), Fx("conduit_power", 1, 0), Fx("night_vision", 1, 0))),
        Triple("⛏️ Topo", "Mina al instante y ve en la oscuridad", listOf(Fx("haste", 5, 0), Fx("night_vision", 1, 0))),
        Triple("🦘 Canguro", "Saltos gigantes sin daño al caer", listOf(Fx("jump_boost", 6, 120), Fx("slow_falling", 1, 120))),
        Triple("👻 Fantasma", "Invisible y cae despacio", listOf(Fx("invisibility", 1, 0), Fx("slow_falling", 1, 0))),
        Triple("💡 Brillar", "Se ve a través de las paredes (para PvP)", listOf(Fx("glowing", 1, 0))),
        Triple("🐢 Trolleo", "Lento, débil y mareado por 30 s", listOf(Fx("slowness", 3, 30), Fx("weakness", 2, 30), Fx("nausea", 1, 30))),
        Triple("🍺 Mareado", "Todo da vueltas por 20 s", listOf(Fx("nausea", 1, 20), Fx("slowness", 1, 20), Fx("blindness", 1, 3))),
        Triple("🌑 Oscuridad", "No ve nada por 15 s", listOf(Fx("darkness", 1, 15), Fx("blindness", 1, 15))),
        Triple("🎈 Globo", "Sube flotando 3 s", listOf(Fx("levitation", 3, 3), Fx("slow_falling", 1, 20))),
    )

    GlassCard(Modifier.enterAnim(1)) {
        CardTitle(Icons.Rounded.FlashOn, "Rápidos", Palette.Warn)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.forEach { (title, desc, fx) ->
                GlassCard(Modifier.widthIn(min = 150.dp, max = 220.dp), padding = PaddingValues(10.dp), onClick = { CmdRunner.run(fx.map { ItemForge.effect(target, it, true) }) }) {
                    Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(desc, style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        SoftButton("Quitar todos los efectos", Icons.Rounded.CleaningServices, { CmdRunner.run("effect clear $target") }, tint = Palette.Bad)
    }

    GlassCard(Modifier.enterAnim(2).animateContentSize()) {
        CardTitle(Icons.Rounded.Science, "A tu gusto", Palette.Ok)
        Text("Elige los que quieras y su nivel (1 = I, hasta 256).", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
        Spacer(Modifier.height(6.dp))
        SegmentedTabs(listOf("Todos", "Buenos", "Malos"), filter, { filter = it })
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ItemForge.EFFECTS.filter { (id, _) -> filter == 0 || (filter == 1) == (id in GOOD) }.forEach { (id, n) ->
                FilterChip(id in chosen, { if (id in chosen) chosen.remove(id) else chosen[id] = 1 }, label = { Text(n) })
            }
        }
        chosen.keys.toList().forEach { id ->
            val lv = chosen[id] ?: 1
            Column(Modifier.padding(top = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${ItemForge.effectName(id)} ${ItemForge.roman(lv)}", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    IconButton({ chosen.remove(id) }) { Icon(Icons.Rounded.Close, "Quitar", tint = Palette.TextDim) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 3, 5, 10, 50, 256).forEach { l -> FilterChip(lv == l, { chosen[id] = l }, label = { Text(if (l == 256) "Máx" else "$l") }) }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        SettingSwitch("Para siempre", "Hasta que se quite o muera", forever, { forever = it }, icon = Icons.Rounded.AllInclusive)
        AnimatedVisibility(!forever) {
            Column {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(10 to "10 s", 30 to "30 s", 60 to "1 min", 300 to "5 min", 1800 to "30 min", 3600 to "1 h").forEach { (sec, l) ->
                        FilterChip(seconds == sec, { seconds = sec }, label = { Text(l) })
                    }
                }
                NumberBox(seconds, { seconds = it.coerceAtLeast(1) }, "Segundos", Modifier.fillMaxWidth())
            }
        }
        SettingSwitch("Ocultar partículas", "Que no se vean las burbujitas", hide, { hide = it }, icon = Icons.Rounded.VisibilityOff)
        val lines = chosen.map { (id, lv) -> ItemForge.effect(target, Fx(id, lv, if (forever) 0 else seconds), hide) }
        if (lines.isNotEmpty()) {
            Spacer(Modifier.height(6.dp)); CommandPreview(lines)
        }
        Spacer(Modifier.height(8.dp))
        GradientButton("Dar efectos", Icons.Rounded.Bolt, {
            if (lines.isEmpty()) UiBus.toast("Elige al menos un efecto") else CmdRunner.run(lines)
        }, Modifier.fillMaxWidth())
    }
}

fun colorOf(mc: String) = when (mc) {
    "red", "dark_red" -> Palette.Bad
    "gold", "yellow" -> Palette.Warn
    "aqua", "blue" -> Palette.Info
    "green", "dark_green" -> Palette.Ok
    "light_purple", "dark_purple" -> Palette.Bedrock
    "gray", "black" -> Palette.TextDim
    else -> Palette.Text
}
