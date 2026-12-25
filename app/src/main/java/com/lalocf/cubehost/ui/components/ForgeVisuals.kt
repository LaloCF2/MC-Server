package com.lalocf.cubehost.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.tools.KnownPlayers
import com.lalocf.cubehost.ui.theme.Palette

/** Icono de un objeto de Minecraft por su id. */
fun itemIcon(id: String): ImageVector = when {
    id.endsWith("_sword") -> GameIcons.Sword
    id.endsWith("_axe") -> GameIcons.Axe
    id.endsWith("_pickaxe") -> GameIcons.Pickaxe
    id.endsWith("_shovel") -> GameIcons.Shovel
    id.endsWith("_hoe") -> GameIcons.Hoe
    id.endsWith("_spear") -> GameIcons.Spear
    id == "turtle_helmet" -> GameIcons.Turtle
    id.endsWith("_helmet") -> GameIcons.Helmet
    id.endsWith("_chestplate") -> GameIcons.Chestplate
    id.endsWith("_leggings") -> GameIcons.Leggings
    id.endsWith("_boots") -> GameIcons.Boots
    id.contains("potion") -> if (id == "potion") GameIcons.Potion else GameIcons.Flask
    id.endsWith("_arrow") -> GameIcons.Arrows
    id.contains("apple") -> GameIcons.Apple
    id.contains("beef") || id.contains("porkchop") -> GameIcons.Steak
    id.contains("chicken") -> GameIcons.Drumstick
    id.contains("bread") -> GameIcons.Bread
    id.contains("bed") && !id.contains("bedrock") -> GameIcons.Bed
    id.contains("torch") -> GameIcons.Torch
    id.contains("chest") -> GameIcons.Chest
    id.contains("log") || id.contains("planks") -> GameIcons.Pine
    id.contains("diamond") || id.contains("emerald") -> GameIcons.Diamond
    else -> when (id) {
        "mace" -> GameIcons.Mace
        "trident" -> GameIcons.Trident
        "bow" -> GameIcons.BowArrow
        "crossbow" -> GameIcons.Crossbow
        "arrow" -> GameIcons.Arrow
        "wind_charge" -> GameIcons.WindGust
        "snowball" -> GameIcons.Snowflake
        "ender_pearl" -> GameIcons.Pearl
        "elytra" -> GameIcons.Elytra
        "shield" -> GameIcons.Shield
        "fishing_rod" -> GameIcons.Hook
        "shears" -> GameIcons.Shears
        "flint_and_steel", "lava_bucket" -> GameIcons.Fire
        "water_bucket" -> GameIcons.Water
        "totem_of_undying" -> GameIcons.Totem
        "experience_bottle" -> GameIcons.Xp
        "firework_rocket" -> GameIcons.Firework
        "cobweb" -> GameIcons.Web
        "tnt" -> GameIcons.Bomb
        "end_crystal" -> GameIcons.Crystal
        "stick" -> GameIcons.Stick
        "blaze_rod" -> GameIcons.Torch
        "compass" -> GameIcons.Compass
        "saddle" -> GameIcons.Horse
        else -> GameIcons.CubeFull
    }
}

/** Color del material, para reconocerlo de un vistazo. */
fun itemTint(id: String): Color {
    val c = when {
        id.startsWith("netherite") -> Color(0xFFA08DB5)
        id.startsWith("diamond") -> Color(0xFF4ADEDB)
        id.startsWith("iron") || id.startsWith("chainmail") || id == "shears" -> Color(0xFFC3CEDA)
        id.startsWith("golden") || id.contains("golden_apple") || id == "totem_of_undying" || id == "blaze_rod" -> Color(0xFFFBBF24)
        id.startsWith("stone") || id == "mace" || id == "flint_and_steel" -> Color(0xFF94A3B8)
        id.startsWith("wooden") || id.startsWith("leather") || id in setOf("bow", "crossbow", "stick", "shield", "fishing_rod") -> Color(0xFFD19A66)
        id == "trident" || id == "turtle_helmet" || id == "water_bucket" -> Color(0xFF2DD4BF)
        id.contains("potion") || id == "tipped_arrow" || id == "elytra" || id == "end_crystal" -> Color(0xFFC084FC)
        id in setOf("tnt", "lava_bucket", "firework_rocket", "cooked_beef") -> Color(0xFFF87171)
        id in setOf("experience_bottle", "ender_pearl") -> Color(0xFF34D399)
        id in setOf("snowball", "wind_charge", "cobweb") -> Color(0xFF93C5FD)
        else -> Color(0xFFA5B4C3)
    }
    // En modo claro se oscurece para que se lea sobre blanco
    return if (Palette.isDark) c else Color(c.red * 0.62f, c.green * 0.62f, c.blue * 0.62f)
}

fun enchantIcon(id: String): ImageVector = when (id) {
    "sharpness", "sweeping_edge" -> GameIcons.Sword
    "smite" -> GameIcons.Skull
    "bane_of_arthropods" -> GameIcons.Ant
    "fire_aspect", "flame" -> GameIcons.Fire
    "knockback", "punch" -> GameIcons.WindGust
    "looting", "fortune" -> GameIcons.Diamond
    "lunge" -> GameIcons.Spear
    "density" -> GameIcons.Weight
    "breach" -> GameIcons.ShieldHalf
    "wind_burst" -> GameIcons.WindGust
    "power" -> GameIcons.ArmFlex
    "infinity" -> Icons.Rounded.AllInclusive
    "multishot" -> GameIcons.Arrows
    "quick_charge" -> GameIcons.Flash
    "piercing" -> GameIcons.Arrow
    "impaling", "loyalty", "riptide" -> GameIcons.Trident
    "channeling" -> GameIcons.Lightning
    "protection" -> GameIcons.Shield
    "fire_protection" -> GameIcons.Fire
    "blast_protection" -> GameIcons.Bomb
    "projectile_protection" -> GameIcons.Target
    "thorns" -> GameIcons.Cactus
    "respiration", "aqua_affinity", "depth_strider" -> GameIcons.Water
    "swift_sneak", "soul_speed" -> GameIcons.Run
    "feather_falling" -> GameIcons.Feather
    "frost_walker" -> GameIcons.Snowflake
    "efficiency" -> GameIcons.Pickaxe
    "silk_touch" -> GameIcons.Feather
    "luck_of_the_sea", "lure" -> GameIcons.Hook
    "unbreaking" -> GameIcons.Anvil
    "mending" -> GameIcons.HammerWrench
    else -> GameIcons.Wand
}

fun attrIcon(id: String): ImageVector = when (id) {
    "attack_damage" -> GameIcons.Swords
    "attack_speed" -> GameIcons.Flash
    "max_health" -> GameIcons.Heart
    "armor" -> GameIcons.Chestplate
    "armor_toughness" -> GameIcons.Shield
    "knockback_resistance" -> GameIcons.Weight
    "attack_knockback" -> GameIcons.WindGust
    "movement_speed" -> GameIcons.Run
    "scale" -> GameIcons.Resize
    "jump_strength" -> GameIcons.ArrowUp
    "safe_fall_distance" -> GameIcons.Feather
    "entity_interaction_range" -> GameIcons.Target
    else -> GameIcons.Flash
}

fun effectIcon(id: String): ImageVector = when (id) {
    "speed" -> GameIcons.Run
    "strength" -> GameIcons.ArmFlex
    "resistance" -> GameIcons.Shield
    "regeneration", "instant_health" -> GameIcons.HeartPulse
    "health_boost", "absorption" -> GameIcons.Heart
    "fire_resistance" -> GameIcons.Fire
    "jump_boost" -> GameIcons.Rabbit
    "haste" -> GameIcons.Pickaxe
    "night_vision" -> GameIcons.Eye
    "invisibility" -> GameIcons.EyeOff
    "water_breathing", "conduit_power" -> GameIcons.Water
    "slow_falling" -> GameIcons.Feather
    "saturation" -> GameIcons.Drumstick
    "glowing" -> GameIcons.Star
    "luck" -> GameIcons.StarFull
    "dolphins_grace" -> GameIcons.Dolphin
    "hero_of_the_village" -> GameIcons.HomeGroup
    "slowness" -> GameIcons.Snail
    "weakness" -> GameIcons.EmoticonDead
    "poison", "instant_damage" -> GameIcons.FlaskEmpty
    "wither" -> GameIcons.Skull
    "levitation" -> GameIcons.Balloon
    "blindness", "darkness" -> GameIcons.Moon
    "nausea" -> GameIcons.EmoticonDizzy
    "hunger" -> GameIcons.Bread
    "mining_fatigue" -> GameIcons.Hammer
    "wind_charged" -> GameIcons.WindGust
    "weaving" -> GameIcons.Web
    "oozing" -> GameIcons.Slime
    "infested" -> GameIcons.Ant
    else -> GameIcons.Flask
}

/** Botón para elegir jugador. Salen los conectados y también los que ya entraron antes. */
@Composable
fun PlayerPicker(
    value: String?, onChange: (String) -> Unit, modifier: Modifier = Modifier, label: String = "Jugador",
    onlineOnly: Boolean = false, everyone: String? = null, tint: Color = Palette.Bedrock,
) {
    val online by ServerManager.players.collectAsState()
    var open by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    PickerField(
        label, if (value == "@a" || value == null && everyone != null) everyone ?: "Todos" else value ?: "Toca para elegir",
        if (value == "@a" || (value == null && everyone != null)) GameIcons.AccountGroup else GameIcons.Account, { open = true }, modifier, tint,
        detail = if (value == null || value == "@a") null else if (online.any { it.name == value }) "Conectado" else "No está conectado ahora",
    )
    if (open) {
        var known by remember { mutableStateOf<List<KnownPlayers.Known>>(emptyList()) }
        LaunchedEffect(online) { known = KnownPlayers.all().filter { it.online || !onlineOnly } }
        PickerSheet(label, { open = false }, icon = GameIcons.AccountGroup, tint = tint, subtitle = if (known.isEmpty()) "Todavía no ha entrado nadie" else null) {
            if (everyone != null) MenuRow(everyone, null, GameIcons.AccountGroup, tint, { onChange("@a"); open = false }, trailing = { CheckDot(value == "@a" || value == null, tint) })
            known.forEach { k ->
                MenuRow(
                    k.name, (if (k.bedrock) "Bedrock" else "Java") + if (k.online) " · conectado" else " · entró antes",
                    if (k.bedrock) Icons.Rounded.PhoneAndroid else Icons.Rounded.Computer, if (k.online) Palette.Ok else Palette.TextDim,
                    { onChange(k.name); open = false }, trailing = { CheckDot(value == k.name, tint) },
                )
            }
            MenuRow("Escribir un nombre", "Los de Bedrock llevan un punto al inicio", Icons.Rounded.Edit, Palette.Info, { open = false; typing = true })
        }
    }
    if (typing) InputDialog("Nombre del jugador", "Ej. .LaloCF", initial = value?.takeIf { it != "@a" } ?: "", onConfirm = { onChange(it.trim()) }, onDismiss = { typing = false })
}

/** Etiqueta pequeña con icono y texto, para poner dentro de una opción. */
@Composable
fun IconLabel(icon: ImageVector, text: String) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp)); androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp)); Text(text, maxLines = 1)
    }
}
