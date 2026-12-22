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
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.lalocf.cubehost.tools.ItemForge
import com.lalocf.cubehost.tools.ItemForge.Attr
import com.lalocf.cubehost.tools.ItemForge.Forged
import com.lalocf.cubehost.tools.ItemForge.Fx
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.theme.Palette

@Composable
private fun NumberBox(value: Int, onChange: (Int) -> Unit, label: String, modifier: Modifier = Modifier, max: Int = Int.MAX_VALUE) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        text, { v -> text = v.filter(Char::isDigit).take(7); text.toIntOrNull()?.let { onChange(it.coerceIn(0, max)) } },
        label = { Text(label) }, singleLine = true, modifier = modifier, shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
private fun DecimalBox(value: Double, onChange: (Double) -> Unit, label: String, modifier: Modifier = Modifier) {
    var text by remember { mutableStateOf(if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()) }
    OutlinedTextField(
        text, { v -> text = v.filter { it.isDigit() || it == '.' || it == '-' }.take(9); text.toDoubleOrNull()?.let(onChange) },
        label = { Text(label) }, singleLine = true, modifier = modifier, shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

/** Niveles comunes para tocar, más una casilla para escribir otro. */
@Composable
private fun LevelPicker(value: Int, onChange: (Int) -> Unit, max: Int, normal: Int? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (listOfNotNull(1, normal, 10, 50, 100, max)).distinct().sorted().forEach { l ->
                SoftChip(value == l, { onChange(l) }, { Text(if (l == max) "Máx" else "$l") }, tint = Palette.Bedrock)
            }
        }
        Spacer(Modifier.width(8.dp))
        NumberBox(value, { onChange(it.coerceIn(1, max)) }, "Nivel", Modifier.width(88.dp), max = max)
    }
}

@Composable
fun CommandPreview(lines: List<String>) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        TextButton({ open = !open }, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Icon(Icons.Rounded.Terminal, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
            Text(if (open) "Ocultar el comando" else "Ver el comando", style = MaterialTheme.typography.labelMedium)
        }
        AnimatedVisibility(open) {
            Text(
                lines.joinToString("\n") { "/$it" },
                fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Palette.TextDim, maxLines = 8, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.Terminal).padding(10.dp).horizontalScroll(rememberScrollState()),
            )
        }
    }
}

@Composable
fun ForgeScreen(onBack: () -> Unit, initialTab: Int = 0) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    val preset by ItemForge.presetTarget.collectAsState()
    var target by rememberSaveable { mutableStateOf(preset ?: "@a") }
    LaunchedEffect(Unit) { ItemForge.loadKits(); ItemForge.presetTarget.value = null }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Forja", subtitle = "Objetos, encantamientos, kits y efectos", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SegmentedTabs(listOf("Forjar", "Kits", "Efectos"), tab, { tab = it })
            ServerOffBanner("Puedes preparar todo; enciéndelo para dárselo a alguien")
            PlayerPicker(target, { target = it }, label = "¿A quién?", everyone = "Todos los conectados")
            when (tab) {
                0 -> ForgeTab(target)
                1 -> KitsTab(target)
                else -> EffectsTab(target)
            }
        }
    }
}

// ----------------------------- Forjar -----------------------------

private data class Template(val title: String, val desc: String, val item: Forged, val ench: Map<String, Int>, val attrs: Map<String, Double> = emptyMap(), val set: Boolean = false)

private val TEMPLATES = listOf(
    Template("Espada rota", "Todo al máximo", Forged("netherite_sword", 1, name = "Espada rota", color = "dark_red", unbreakable = true), mapOf("sharpness" to 255, "fire_aspect" to 10, "knockback" to 3, "looting" to 10, "sweeping_edge" to 10)),
    Template("Arco de un tiro", "Poder 255 y flechas infinitas", Forged("bow", 1, name = "Arco de un tiro", color = "green", unbreakable = true), mapOf("power" to 255, "punch" to 3, "flame" to 1, "infinity" to 1)),
    Template("Armadura rota", "Las 4 piezas con vida extra", Forged("netherite_chestplate", 1, name = "Armadura rota", color = "dark_red", unbreakable = true), mapOf("protection" to 255, "thorns" to 10), mapOf("max_health" to 10.0), set = true),
    Template("Pico mágico", "Rompe al instante, con fortuna", Forged("netherite_pickaxe", 1, name = "Pico mágico", color = "aqua", unbreakable = true), mapOf("efficiency" to 255, "fortune" to 10)),
    Template("Tridente de rayos", "Vuelve solo y lanza rayos", Forged("trident", 1, name = "Tridente de rayos", color = "aqua", unbreakable = true), mapOf("impaling" to 100, "loyalty" to 5, "channeling" to 1)),
    Template("Maza del trueno", "Golpes desde el cielo", Forged("mace", 1, name = "Maza del trueno", color = "yellow", unbreakable = true), mapOf("density" to 100, "breach" to 10, "wind_burst" to 3)),
    Template("Palo de un golpe", "Parece un palo cualquiera", Forged("stick", 1, name = "Palo legendario", color = "light_purple", glint = true), mapOf("knockback" to 10), mapOf("attack_damage" to 1000.0)),
    Template("Élitros irrompibles", "Vuela sin gastarlos", Forged("elytra", 1, name = "Alas", color = "aqua", unbreakable = true), emptyMap()),
)

@Composable
private fun ForgeTab(target: String) {
    var item by remember { mutableStateOf("netherite_sword") }
    var count by remember { mutableIntStateOf(1) }
    val enchants = remember { mutableStateMapOf<String, Int>() }
    var name by remember { mutableStateOf("") }
    var color by remember { mutableStateOf("gold") }
    var unbreakable by remember { mutableStateOf(true) }
    var glint by remember { mutableStateOf(false) }
    val attrs = remember { mutableStateMapOf<String, Double>() }
    val effects = remember { mutableStateMapOf<String, Pair<Int, Int>>() } // nivel, segundos
    var saveKit by remember { mutableStateOf(false) }
    var lore1 by remember { mutableStateOf("") }
    var lore2 by remember { mutableStateOf("") }
    var hideEnch by remember { mutableStateOf(false) }
    var rarity by remember { mutableStateOf("") }
    var fireproof by remember { mutableStateOf(false) }
    var fullSet by remember { mutableStateOf(true) }
    var window by remember { mutableStateOf<String?>(null) }

    val isPotion = item.contains("potion") || item == "tipped_arrow"
    val forged = Forged(
        item, count, enchants.toMap(), name, color, unbreakable, glint,
        attrs.map { (k, v) -> Attr(k, v) }, if (isPotion) effects.map { (k, v) -> Fx(k, v.first, v.second) } else emptyList(),
        lore = listOf(lore1, lore2).filter { it.isNotBlank() }, hideEnchants = hideEnch, rarity = rarity, fireproof = fireproof,
    )
    val set = if (fullSet) ItemForge.armorSet(item) else null
    val cmds = set?.map { piece -> ItemForge.give(target, forged.copy(item = piece)) } ?: listOf(ItemForge.give(target, forged))

    fun useTemplate(t: Template) {
        item = t.item.item; count = t.item.count
        enchants.clear(); enchants.putAll(t.ench); attrs.clear(); attrs.putAll(t.attrs)
        name = t.item.name; color = t.item.color; unbreakable = t.item.unbreakable; glint = t.item.glint
        if (t.set) fullSet = true
    }

    // ---------- Vista previa (como se ve en el juego) ----------
    GlassCard(Modifier.enterAnim(1).animateContentSize(), highlight = itemTint(item)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(itemIcon(item), itemTint(item), 64.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    forged.title + if (set != null) " (las 4 piezas)" else if (count > 1) " x$count" else "",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    color = if (name.isNotBlank()) colorOf(color) else if (enchants.isNotEmpty() || rarity == "rare") Palette.Info else if (rarity == "epic") Palette.Bedrock else Palette.Text,
                )
                val lines = ItemForge.tooltip(forged)
                if (lines.isEmpty()) Text("Sin encantamientos ni poderes todavía", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                lines.take(8).forEach { (k, t) ->
                    Text(
                        t, style = MaterialTheme.typography.labelMedium,
                        color = when (k) { "ench" -> Palette.TextDim; "attr" -> Palette.Info; "fx" -> Palette.Ok; "lore" -> Palette.Bedrock; else -> Palette.Warn },
                    )
                }
                if (lines.size > 8) Text("y ${lines.size - 8} más…", style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
            }
        }
        Spacer(Modifier.height(12.dp))
        SoftButton("Empezar con una plantilla", GameIcons.Star, { window = "template" }, Modifier.fillMaxWidth(), tint = itemTint(item))
    }

    // ---------- Los cuatro pasos: cada uno abre su ventana ----------
    PickerField("1. El objeto", ItemForge.name(item) + if (count > 1) " x$count" else "", itemIcon(item), { window = "item" }, Modifier.enterAnim(2), itemTint(item), detail = if (set != null) "Se dan las 4 piezas" else null)
    PickerField(
        "2. Encantamientos", if (enchants.isEmpty()) "Ninguno" else "${enchants.size} elegido${if (enchants.size == 1) "" else "s"}", GameIcons.Wand, { window = "ench" }, Modifier.enterAnim(3), Palette.Bedrock,
        detail = enchants.entries.take(4).joinToString(" · ") { "${ItemForge.enchName(it.key)} ${ItemForge.roman(it.value)}" },
    )
    if (isPotion) PickerField(
        "Efectos de la poción", if (effects.isEmpty()) "Ninguno" else "${effects.size} elegido${if (effects.size == 1) "" else "s"}", GameIcons.Flask, { window = "fx" }, tint = Palette.Ok,
        detail = effects.entries.take(4).joinToString(" · ") { ItemForge.effectName(it.key) },
    )
    PickerField(
        "3. Poderes extra", if (attrs.isEmpty()) "Ninguno" else "${attrs.size} elegido${if (attrs.size == 1) "" else "s"}", GameIcons.Flash, { window = "attr" }, Modifier.enterAnim(4), Palette.Warn,
        detail = attrs.keys.take(4).joinToString(" · ") { ItemForge.attrName(it) },
    )
    PickerField(
        "4. Nombre y detalles", name.ifBlank { "Sin nombre propio" }, Icons.Rounded.Sell, { window = "name" }, Modifier.enterAnim(5), Palette.Info,
        detail = listOfNotNull(if (unbreakable) "Irrompible" else null, if (fireproof) "No se quema" else null, if (glint) "Con brillo" else null, if (hideEnch) "Encantamientos ocultos" else null).joinToString(" · "),
    )

    GlassCard(Modifier.enterAnim(6), highlight = MaterialTheme.colorScheme.primary) {
        GradientButton("Dar a ${if (target == "@a") "todos" else target}", Icons.Rounded.CardGiftcard, { CmdRunner.run(cmds) }, Modifier.fillMaxWidth())
        ActionGroup("") {
            SoftButton("Encantar lo de su mano", Icons.Rounded.PanTool, {
                if (enchants.isEmpty()) UiBus.toast("Elige al menos un encantamiento")
                else CmdRunner.run(listOf(ItemForge.enchantHeld(target, enchants.toMap())))
            }, tint = Palette.Bedrock)
            SoftButton("Guardar en un kit", GameIcons.Backpack, { saveKit = true }, tint = Palette.Ok)
        }
        CommandPreview(cmds)
        if (!ItemForge.supported) Text("Tu servidor es muy viejo para la Forja (necesita 1.21 o más nuevo).", color = Palette.Warn, style = MaterialTheme.typography.bodySmall)
    }

    // ---------- Ventanas ----------
    when (window) {
        "template" -> PickerSheet("Plantillas", { window = null }, "Un toque y queda listo; luego puedes cambiarle lo que quieras", GameIcons.Star) {
            TEMPLATES.forEach { t -> MenuRow(t.title, t.desc, itemIcon(t.item.item), itemTint(t.item.item), { useTemplate(t); window = null }) }
        }
        "item" -> ItemSheet(item, count, fullSet, { id -> item = id; count = ItemForge.defaultCount(id) }, { count = it }, { fullSet = it }) { window = null }
        "ench" -> EnchantSheet(item, enchants) { window = null }
        "attr" -> PickerSheet("Poderes extra", { window = null }, "Funcionan al tenerlo en la mano (armas) o puesto (armadura)", GameIcons.Flash, Palette.Warn, footer = {
            GradientButton("Listo", Icons.Rounded.Check, { window = null }, Modifier.fillMaxWidth())
        }) {
            ItemForge.ATTRS.forEach { a ->
                val v = attrs[a.id]
                ToggleRow(a.name, a.hint, attrIcon(a.id), v != null, { on -> if (on) attrs[a.id] = a.defaultAmount else attrs.remove(a.id) }, Palette.Warn) {
                    if (v != null) DecimalBox(v, { attrs[a.id] = it }, "Cantidad", Modifier.fillMaxWidth())
                }
            }
        }
        "fx" -> PickerSheet("Efectos de la poción", { window = null }, "Segundos en 0 = para siempre", GameIcons.Flask, Palette.Ok, footer = {
            GradientButton("Listo", Icons.Rounded.Check, { window = null }, Modifier.fillMaxWidth())
        }) {
            ItemForge.EFFECTS.forEach { (id, n) ->
                val v = effects[id]
                ToggleRow(n, null, effectIcon(id), v != null, { on -> if (on) effects[id] = 2 to (if (id.startsWith("instant")) 1 else 60) else effects.remove(id) }, Palette.Ok) {
                    if (v != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberBox(v.first, { effects[id] = it.coerceIn(1, 256) to v.second }, "Nivel", Modifier.weight(1f), max = 256)
                        NumberBox(v.second, { effects[id] = v.first to it }, "Segundos", Modifier.weight(1f))
                    }
                }
            }
        }
        "name" -> PickerSheet("Nombre y detalles", { window = null }, icon = Icons.Rounded.Sell, tint = Palette.Info, footer = {
            GradientButton("Listo", Icons.Rounded.Check, { window = null }, Modifier.fillMaxWidth())
        }) {
            OutlinedTextField(name, { name = it.take(48) }, label = { Text("Nombre (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.height(10.dp))
            Text("Color del nombre", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
            ChipRow { ItemForge.COLORS.forEach { (id, n) -> SoftChip(color == id, { color = id }, { Text(n) }, tint = colorOf(id)) } }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(lore1, { lore1 = it.take(60) }, label = { Text("Descripción, línea 1") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(lore2, { lore2 = it.take(60) }, label = { Text("Descripción, línea 2") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.height(10.dp))
            Text("Rareza (color del nombre si no le pones uno)", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
            ChipRow { ItemForge.RARITIES.forEach { (id, n) -> SoftChip(rarity == id, { rarity = id }, { Text(n) }) } }
            SettingSwitch("Irrompible", "Nunca se gasta", unbreakable, { unbreakable = it }, icon = GameIcons.Shield)
            SettingSwitch("No se quema", "No se pierde en lava ni fuego", fireproof, { fireproof = it }, icon = GameIcons.Fire)
            SettingSwitch("Brillo de encantado", "Brilla aunque no tenga encantamientos", glint, { glint = it }, icon = GameIcons.Star)
            SettingSwitch("Ocultar encantamientos", "Que nadie sepa qué tan rota está", hideEnch, { hideEnch = it }, icon = GameIcons.EyeOff)
        }
    }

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
                    ?: ItemForge.Kit("k" + System.currentTimeMillis(), kitName, "Backpack", "Hecho en la Forja", newItems, custom = true)
                ItemForge.saveKit(kit)
                UiBus.toast("Guardado en \"$kitName\" (${kit.items.size} objeto(s))")
                saveKit = false
            },
            onDismiss = { saveKit = false },
        )
    }
}

@Composable
private fun ItemSheet(item: String, count: Int, fullSet: Boolean, onItem: (String) -> Unit, onCount: (Int) -> Unit, onSet: (Boolean) -> Unit, onDismiss: () -> Unit) {
    var kind by remember { mutableStateOf(ItemForge.def(item)?.kind ?: ItemForge.Kind.WEAPON) }
    var query by remember { mutableStateOf("") }
    val list = if (query.isBlank()) ItemForge.ITEMS.filter { it.kind == kind } else ItemForge.ITEMS.filter { it.name.contains(query.trim(), true) || it.id.contains(query.trim().replace(' ', '_'), true) }
    PickerSheet("Elige el objeto", onDismiss, icon = itemIcon(item), tint = itemTint(item), query = query, onQuery = { query = it }, footer = {
        Column {
            if (ItemForge.armorSet(item) != null) SettingSwitch("Dar las 4 piezas", "Casco, peto, pantalones y botas iguales", fullSet, onSet, icon = GameIcons.Chestplate)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Cantidad", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
                    Stepper("$count", { onCount((count - 1).coerceAtLeast(1)) }, { onCount((count + 1).coerceAtMost(6400)) })
                }
                GradientButton("Usar ${ItemForge.name(item)}", Icons.Rounded.Check, onDismiss)
            }
        }
    }) {
        if (query.isBlank()) {
            ChipRow { ItemForge.Kind.entries.forEach { k -> SoftChip(kind == k, { kind = k }, { IconLabel(GameIcons.of(k.icon), k.label) }) } }
            Spacer(Modifier.height(8.dp))
        }
        TileGrid { list.forEach { d -> ActionTile(d.name, itemIcon(d.id), { onItem(d.id) }, selected = item == d.id, tint = itemTint(d.id)) } }
        if (query.isNotBlank()) {
            val id = query.trim().lowercase().removePrefix("minecraft:").replace(' ', '_')
            Spacer(Modifier.height(10.dp))
            if (list.none { it.id == id }) MenuRow("Usar \"$id\"", "Escribe el nombre en inglés de cualquier objeto del juego (ej. diamond_block)", Icons.Rounded.Edit, Palette.Info, { onItem(id); query = "" })
        } else Text("Para cualquier otro objeto del juego, escríbelo en el buscador en inglés.", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
    }
}

@Composable
private fun EnchantSheet(item: String, enchants: MutableMap<String, Int>, onDismiss: () -> Unit) {
    var all by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var bulk by remember { mutableIntStateOf(ItemForge.MAX_LEVEL) }
    val suggested = ItemForge.suggestedEnchants(item)
    val list = (if (all || query.isNotBlank() || suggested.isEmpty()) ItemForge.ENCHANTS else suggested).filter { query.isBlank() || it.name.contains(query.trim(), true) || it.id.contains(query.trim(), true) }
    PickerSheet("Encantamientos", onDismiss, "Hasta nivel ${ItemForge.MAX_LEVEL}, el máximo que guarda Minecraft", GameIcons.Wand, Palette.Bedrock, query, { query = it }, footer = {
        GradientButton(if (enchants.isEmpty()) "Listo" else "Listo (${enchants.size})", Icons.Rounded.Check, onDismiss, Modifier.fillMaxWidth())
    }) {
        SegmentedTabs(listOf("Los de este objeto", "Todos"), if (all) 1 else 0, { all = it == 1 })
        Spacer(Modifier.height(10.dp))
        Text("Poner varios de una vez", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
        Spacer(Modifier.height(6.dp))
        LevelPicker(bulk, { bulk = it }, ItemForge.MAX_LEVEL)
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton("Todos los que van", Icons.Rounded.DoneAll, {
                suggested.forEach { e ->
                    // los que se pelean entre sí: se deja uno solo
                    if (e.id in setOf("smite", "bane_of_arthropods", "riptide", "silk_touch", "infinity", "frost_walker")) return@forEach
                    if (e.id.endsWith("_protection")) return@forEach
                    enchants[e.id] = if (e.max == 1) 1 else bulk
                }
            }, Modifier.weight(1f), tint = Palette.Bedrock)
            SoftButton("Quitar todos", Icons.Rounded.Close, { enchants.clear() }, enabled = enchants.isNotEmpty(), tint = Palette.Bad)
        }
        list.forEach { e ->
            val lvl = enchants[e.id]
            ToggleRow(
                e.name + (lvl?.let { " ${ItemForge.roman(it)}" } ?: ""), "Normal: hasta ${e.max}", enchantIcon(e.id), lvl != null,
                { on -> if (on) enchants[e.id] = if (e.max == 1) 1 else bulk else enchants.remove(e.id) }, Palette.Bedrock,
                value = if (e.max == 1) null else { { if (lvl != null) LevelPicker(lvl, { enchants[e.id] = it }, ItemForge.MAX_LEVEL, e.max) } },
            )
        }
        if ((enchants["protection"] ?: 0) > 4) Text(
            "La protección del juego llega a un máximo de 80 % aunque pongas 255. Para ser casi inmortal, suma \"Armadura\" y \"Vida extra\" en Poderes extra.",
            style = MaterialTheme.typography.bodySmall, color = Palette.Warn, modifier = Modifier.padding(top = 8.dp),
        )
    }
}

// ----------------------------- Kits -----------------------------

@Composable
fun kitTint(k: ItemForge.Kit) = when (k.group) {
    "Divertidos" -> Palette.Bedrock
    "Trabajo" -> Palette.Ok
    else -> if (k.custom) MaterialTheme.colorScheme.primary else Palette.Bad
}

/** Ventana para elegir un kit (también se usa en la Arena PvP). */
@Composable
fun KitSheet(current: String, onPick: (ItemForge.Kit) -> Unit, onDismiss: () -> Unit) {
    val customs by ItemForge.customKits.collectAsState()
    val groups = (if (customs.isNotEmpty()) listOf("Míos") else emptyList()) + ItemForge.KIT_GROUPS
    var group by remember { mutableStateOf(if (customs.any { it.id == current }) "Míos" else ItemForge.BUILTIN_KITS.firstOrNull { it.id == current }?.group ?: "PvP") }
    PickerSheet("Elige el kit", onDismiss, icon = GameIcons.Backpack, tint = Palette.Bad) {
        SegmentedTabs(groups, groups.indexOf(group).coerceAtLeast(0), { group = groups[it] })
        Spacer(Modifier.height(10.dp))
        (if (group == "Míos") customs else ItemForge.BUILTIN_KITS.filter { it.group == group }).forEach { k ->
            MenuRow(k.name, k.desc, GameIcons.of(k.icon), kitTint(k), { onPick(k); onDismiss() }, trailing = { CheckDot(k.id == current, kitTint(k)) })
        }
    }
}

@Composable
private fun KitsTab(target: String) {
    val customs by ItemForge.customKits.collectAsState()
    var clearFirst by rememberSaveable { mutableStateOf(true) }
    var deleting by remember { mutableStateOf<ItemForge.Kit?>(null) }
    val groups = listOf("Míos") + ItemForge.KIT_GROUPS
    var group by rememberSaveable { mutableStateOf(if (customs.isNotEmpty()) "Míos" else "PvP") }
    var open by rememberSaveable { mutableStateOf<String?>(null) }

    SegmentedTabs(groups, groups.indexOf(group), { group = groups[it] })
    GlassCard(Modifier.enterAnim(1), padding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
        SettingSwitch("Vaciar el inventario antes", "Para que todos empiecen igual", clearFirst, { clearFirst = it }, icon = Icons.Rounded.DeleteSweep)
    }
    val list = if (group == "Míos") customs else ItemForge.BUILTIN_KITS.filter { it.group == group }
    if (list.isEmpty()) EmptyState(GameIcons.Backpack, "Todavía no tienes kits", "En \"Forjar\" arma un objeto y toca \"Guardar en un kit\".")
    list.forEachIndexed { i, kit ->
        val tint = kitTint(kit)
        GlassCard(Modifier.enterAnim(i + 2), onClick = { open = kit.id }, padding = PaddingValues(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(GameIcons.of(kit.icon), tint, 48.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(kit.name, style = MaterialTheme.typography.titleMedium)
                    Text(kit.desc, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                    Text("${kit.items.size} objeto${if (kit.items.size == 1) "" else "s"}" + if (kit.effects.isNotEmpty()) " · ${kit.effects.size} efecto${if (kit.effects.size == 1) "" else "s"}" else "", style = MaterialTheme.typography.labelSmall, color = tint)
                }
                SoftButton("Dar", null, { CmdRunner.run(ItemForge.kitCommands(target, kit, clearFirst)) }, tint = tint)
            }
        }
    }
    open?.let { id ->
        val kit = (customs + ItemForge.BUILTIN_KITS).firstOrNull { it.id == id }
        if (kit == null) open = null
        else PickerSheet(kit.name, { open = null }, kit.desc, GameIcons.of(kit.icon), kitTint(kit), footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                GradientButton("Dar a ${if (target == "@a") "todos" else target}", Icons.Rounded.CardGiftcard, { CmdRunner.run(ItemForge.kitCommands(target, kit, clearFirst)) }, Modifier.weight(1f))
                if (kit.custom) SoftButton("", Icons.Rounded.Delete, { deleting = kit }, tint = Palette.Bad)
                else SoftButton("", Icons.Rounded.ContentCopy, {
                    ItemForge.saveKit(kit.copy(id = "k" + System.currentTimeMillis(), name = kit.name + " (mío)", custom = true))
                    UiBus.toast("Copiado a \"Míos\": ahí puedes agregarle cosas desde Forjar")
                })
            }
        }) {
            kit.items.forEach { f ->
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(itemIcon(f.item), itemTint(f.item), 38.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.title + if (f.count > 1) " x${f.count}" else "", style = MaterialTheme.typography.titleSmall)
                        val lines = ItemForge.tooltip(f)
                        if (lines.isNotEmpty()) Text(lines.joinToString(" · ") { it.second }, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                    }
                }
            }
            kit.effects.forEach { e ->
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(effectIcon(e.id), Palette.Ok, 38.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("${ItemForge.effectName(e.id)} ${ItemForge.roman(e.level)}", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
    deleting?.let { k ->
        ConfirmDialog("Borrar kit", "¿Borrar \"${k.name}\"?", confirm = "Borrar", danger = true, onConfirm = { open = null; ItemForge.deleteKit(k.id) }, onDismiss = { deleting = null })
    }
}

// ----------------------------- Efectos -----------------------------

private val GOOD = setOf(
    "speed", "strength", "resistance", "regeneration", "health_boost", "absorption", "fire_resistance", "jump_boost", "haste", "night_vision",
    "invisibility", "water_breathing", "slow_falling", "saturation", "instant_health", "luck", "dolphins_grace", "conduit_power", "hero_of_the_village", "glowing",
)

private data class FxPreset(val title: String, val desc: String, val icon: String, val good: Boolean, val fx: List<Fx>)

private val FX_PRESETS = listOf(
    FxPreset("Superpoderes", "Rápido, fuerte y se cura solo", "ArmFlex", true, listOf(Fx("speed", 3, 0), Fx("strength", 5, 0), Fx("resistance", 3, 0), Fx("regeneration", 3, 0), Fx("jump_boost", 3, 0), Fx("night_vision", 1, 0))),
    FxPreset("Invencible", "No recibe daño", "Shield", true, listOf(Fx("resistance", 5, 0), Fx("fire_resistance", 1, 0), Fx("water_breathing", 1, 0))),
    FxPreset("Curar todo", "Vida y hambre llenas", "HeartPulse", true, listOf(Fx("instant_health", 10, 1), Fx("saturation", 10, 1))),
    FxPreset("Velocista", "Corre como rayo", "Run", true, listOf(Fx("speed", 6, 120), Fx("jump_boost", 2, 120))),
    FxPreset("Pez", "Respira y nada rapidísimo", "Dolphin", true, listOf(Fx("water_breathing", 1, 0), Fx("dolphins_grace", 1, 0), Fx("conduit_power", 1, 0), Fx("night_vision", 1, 0))),
    FxPreset("Topo", "Mina al instante y ve en lo oscuro", "Pickaxe", true, listOf(Fx("haste", 5, 0), Fx("night_vision", 1, 0))),
    FxPreset("Canguro", "Salta altísimo sin lastimarse", "Rabbit", true, listOf(Fx("jump_boost", 6, 120), Fx("slow_falling", 1, 120))),
    FxPreset("Fantasma", "Invisible y cae despacio", "Ghost", true, listOf(Fx("invisibility", 1, 0), Fx("slow_falling", 1, 0))),
    FxPreset("Brillar", "Se ve a través de las paredes", "Star", true, listOf(Fx("glowing", 1, 0))),
    FxPreset("Trolleo", "Lento, débil y mareado", "Turtle", false, listOf(Fx("slowness", 3, 30), Fx("weakness", 2, 30), Fx("nausea", 1, 30))),
    FxPreset("Mareado", "Todo da vueltas 20 s", "EmoticonDizzy", false, listOf(Fx("nausea", 1, 20), Fx("slowness", 1, 20), Fx("blindness", 1, 3))),
    FxPreset("Oscuridad", "No ve nada 15 s", "Moon", false, listOf(Fx("darkness", 1, 15), Fx("blindness", 1, 15))),
    FxPreset("Globo", "Sube flotando 3 s", "Balloon", false, listOf(Fx("levitation", 3, 3), Fx("slow_falling", 1, 20))),
)

@Composable
private fun EffectsTab(target: String) {
    val chosen = remember { mutableStateMapOf<String, Int>() } // nivel
    var seconds by rememberSaveable { mutableIntStateOf(300) }
    var forever by rememberSaveable { mutableStateOf(false) }
    var hide by rememberSaveable { mutableStateOf(false) }
    var filter by remember { mutableIntStateOf(0) }
    var picking by remember { mutableStateOf(false) }

    GlassCard(Modifier.enterAnim(1)) {
        CardHeader(GameIcons.Flash, "Rápidos", Palette.Warn, "Un toque y se aplica")
        ActionGroup("") {
            FX_PRESETS.forEach { p -> SoftButton(p.title, GameIcons.of(p.icon), { CmdRunner.run(p.fx.map { ItemForge.effect(target, it, true) }) }, tint = if (p.good) Palette.Ok else Palette.Bad) }
            SoftButton("Quitar todos", Icons.Rounded.CleaningServices, { CmdRunner.run("effect clear $target") }, tint = Palette.TextDim)
        }
    }

    GlassCard(Modifier.enterAnim(2).animateContentSize()) {
        CardHeader(GameIcons.Flask, "A tu gusto", Palette.Ok, "Junta los que quieras con su nivel")
        Spacer(Modifier.height(12.dp))
        PickerField(
            "Efectos", if (chosen.isEmpty()) "Toca para elegir" else "${chosen.size} elegido${if (chosen.size == 1) "" else "s"}", GameIcons.Flask, { picking = true }, tint = Palette.Ok,
            detail = chosen.entries.joinToString(" · ") { "${ItemForge.effectName(it.key)} ${ItemForge.roman(it.value)}" },
        )
        SettingSwitch("Para siempre", "Hasta que se quite o muera", forever, { forever = it }, icon = Icons.Rounded.AllInclusive)
        AnimatedVisibility(!forever) {
            ChipRow {
                listOf(10 to "10 s", 30 to "30 s", 60 to "1 min", 300 to "5 min", 1800 to "30 min", 3600 to "1 h").forEach { (sec, l) ->
                    SoftChip(seconds == sec, { seconds = sec }, { Text(l) }, tint = Palette.Ok)
                }
            }
        }
        SettingSwitch("Ocultar partículas", "Que no se vean las burbujitas", hide, { hide = it }, icon = GameIcons.EyeOff)
        val lines = chosen.map { (id, lv) -> ItemForge.effect(target, Fx(id, lv, if (forever) 0 else seconds), hide) }
        Spacer(Modifier.height(8.dp))
        GradientButton("Dar efectos", Icons.Rounded.Bolt, { CmdRunner.run(lines) }, Modifier.fillMaxWidth(), enabled = lines.isNotEmpty())
        if (lines.isNotEmpty()) CommandPreview(lines)
    }

    if (picking) PickerSheet("Efectos", { picking = false }, icon = GameIcons.Flask, tint = Palette.Ok, footer = {
        GradientButton("Listo", Icons.Rounded.Check, { picking = false }, Modifier.fillMaxWidth())
    }) {
        SegmentedTabs(listOf("Todos", "Buenos", "Malos"), filter, { filter = it })
        Spacer(Modifier.height(8.dp))
        ItemForge.EFFECTS.filter { (id, _) -> filter == 0 || (filter == 1) == (id in GOOD) }.forEach { (id, n) ->
            val lv = chosen[id]
            ToggleRow(n + (lv?.let { " ${ItemForge.roman(it)}" } ?: ""), null, effectIcon(id), lv != null, { on -> if (on) chosen[id] = 1 else chosen.remove(id) }, if (id in GOOD) Palette.Ok else Palette.Bad) {
                if (lv != null) LevelPicker(lv, { chosen[id] = it }, 256, 2)
            }
        }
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
