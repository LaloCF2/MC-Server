package com.lalocf.cubehost.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.ui.theme.Palette

/** Dentro de un [ActionGroup] los botones se dibujan como cuadros con icono arriba (igual que los atajos de Inicio). */
val LocalTiles = staticCompositionLocalOf { false }

/**
 * Cuadrícula pareja: todas las celdas miden lo mismo de ancho y cada fila lo mismo de alto.
 * El número de columnas sale del espacio disponible, así se acomoda sola en teléfono, tableta y horizontal.
 */
@Composable
fun TileGrid(modifier: Modifier = Modifier, minCell: Dp = 86.dp, gap: Dp = 8.dp, content: @Composable () -> Unit) {
    Layout(content, modifier.fillMaxWidth()) { measurables, constraints ->
        if (measurables.isEmpty()) return@Layout layout(constraints.minWidth, 0) {}
        val g = gap.roundToPx()
        val width = constraints.maxWidth
        val fit = ((width + g) / (minCell.roundToPx() + g)).coerceIn(2, 8)
        // 4 botones se ven mejor en 2 x 2 que con uno suelto abajo
        val cols = if (measurables.size == 4 && fit == 3) 2 else minOf(fit, maxOf(measurables.size, 2))
        val cell = (width - g * (cols - 1)) / cols
        val rows = measurables.chunked(cols).map { row ->
            val h = row.maxOf { it.maxIntrinsicHeight(cell) }
            row.map { it.measure(Constraints.fixed(cell, h)) }
        }
        val total = rows.sumOf { it.first().height } + g * (rows.size - 1)
        layout(width, total) {
            var y = 0
            rows.forEach { row ->
                row.forEachIndexed { i, p -> p.placeRelative(i * (cell + g), y) }
                y += row.first().height + g
            }
        }
    }
}

/** Cuadro de acción: icono en su insignia de color y el texto debajo. */
@Composable
fun ActionTile(
    text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, tint: Color = MaterialTheme.colorScheme.primary, selected: Boolean = false,
    /** true cuando va directo sobre el fondo (Inicio) y no dentro de una tarjeta. */
    raised: Boolean = false, badge: Dp = 36.dp, busy: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, spring(stiffness = Spring.StiffnessMediumLow), label = "tile")
    val shape = RoundedCornerShape(if (raised) 24.dp else 18.dp)
    val bg = when {
        selected -> Brush.verticalGradient(listOf(tint.copy(alpha = 0.24f), tint.copy(alpha = 0.10f)))
        raised -> Brush.verticalGradient(listOf(Palette.CardHi.copy(alpha = 0.85f), Palette.Card.copy(alpha = 0.92f)))
        else -> Brush.verticalGradient(listOf(Palette.Edge.copy(alpha = 0.055f), Palette.Edge.copy(alpha = 0.025f)))
    }
    Column(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.5f }
            .clip(shape)
            .background(bg)
            .border(1.dp, if (selected) tint.copy(alpha = 0.6f) else Palette.Edge.copy(alpha = 0.09f), shape)
            .clickable(interaction, LocalIndication.current, enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            IconBadge(icon ?: Icons.Rounded.PlayArrow, tint, badge)
            if (busy) CircularProgressIndicator(Modifier.size(badge), strokeWidth = 2.dp, color = tint)
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text, style = MaterialTheme.typography.labelMedium.copy(lineHeight = 15.sp, letterSpacing = 0.sp),
            textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
            color = if (selected) tint else Palette.Text,
        )
    }
}

/** Opción que se elige tocando. Más compacta que la de Material: no deja huecos entre filas. */
@Composable
fun SoftChip(
    selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null, enabled: Boolean = true, tint: Color = MaterialTheme.colorScheme.primary,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, label = "chip")
    val fg by animateColorAsState(if (selected) tint else Palette.TextDim, label = "chipFg")
    val bg by animateColorAsState(if (selected) tint.copy(alpha = 0.20f) else Palette.Edge.copy(alpha = 0.04f), label = "chipBg")
    val line by animateColorAsState(if (selected) tint.copy(alpha = 0.55f) else Palette.Edge.copy(alpha = 0.10f), label = "chipLine")
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.5f }
            .clip(shape).background(bg).border(1.dp, line, shape)
            .clickable(interaction, LocalIndication.current, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides fg, LocalTextStyle provides MaterialTheme.typography.labelLarge) {
            if (leadingIcon != null) {
                leadingIcon(); Spacer(Modifier.width(6.dp))
            }
            label()
        }
    }
}

/** Fila de opciones que se desliza de lado. */
@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** Botón que muestra lo que está elegido y abre una ventana para cambiarlo. */
@Composable
fun PickerField(
    label: String, value: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary, detail: String? = null, enabled: Boolean = true, busy: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, spring(stiffness = Spring.StiffnessMediumLow), label = "pick")
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier.fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.5f }
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(tint.copy(alpha = 0.16f), Palette.Edge.copy(alpha = 0.03f))))
            .border(1.dp, tint.copy(alpha = 0.32f), shape)
            .clickable(interaction, LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, tint, 42.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
            Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = tint)
        else Icon(Icons.Rounded.UnfoldMore, "Elegir", tint = tint)
    }
}

/** Ventana que sube desde abajo, con título, buscador opcional y contenido que se desliza. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickerSheet(
    title: String, onDismiss: () -> Unit, subtitle: String? = null, icon: ImageVector? = null, tint: Color = MaterialTheme.colorScheme.primary,
    query: String? = null, onQuery: (String) -> Unit = {}, footer: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss, containerColor = Palette.CardHi, contentColor = Palette.Text,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    IconBadge(icon, tint, 42.dp); Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                }
                IconButton(onDismiss) { Icon(Icons.Rounded.Close, "Cerrar", tint = Palette.TextDim) }
            }
            if (query != null) {
                Spacer(Modifier.height(10.dp))
                SearchField(query, onQuery)
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 12.dp), content = content)
            if (footer != null) {
                Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp)) { footer() }
            }
        }
    }
}

@Composable
fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier, hint: String = "Buscar") {
    OutlinedTextField(
        query, onQuery, modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
        placeholder = { Text(hint) }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = { if (query.isNotEmpty()) IconButton({ onQuery("") }) { Icon(Icons.Rounded.Close, "Borrar") } },
    )
}

/** Fila que se prende y se apaga, con espacio para el valor cuando está prendida. */
@Composable
fun ToggleRow(
    title: String, subtitle: String?, icon: ImageVector, on: Boolean, onToggle: (Boolean) -> Unit,
    tint: Color = MaterialTheme.colorScheme.primary, value: (@Composable () -> Unit)? = null,
) {
    val bg by animateColorAsState(if (on) tint.copy(alpha = 0.13f) else Palette.Edge.copy(alpha = 0.03f), label = "tgBg")
    val line by animateColorAsState(if (on) tint.copy(alpha = 0.45f) else Palette.Edge.copy(alpha = 0.07f), label = "tgLine")
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(shape).background(bg).border(1.dp, line, shape)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Checkbox) { onToggle(!on) }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(icon, if (on) tint else Palette.TextDim, 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
            }
            Spacer(Modifier.width(8.dp))
            CheckDot(on, tint)
        }
        AnimatedVisibility(on && value != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) { value?.invoke() }
        }
    }
}

@Composable
fun CheckDot(on: Boolean, tint: Color = MaterialTheme.colorScheme.primary) {
    val bg by animateColorAsState(if (on) tint else Color.Transparent, label = "dotBg")
    Box(
        Modifier.size(24.dp).clip(CircleShape).background(bg).border(2.dp, if (on) tint else Palette.TextDim.copy(alpha = 0.6f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { if (on) Icon(Icons.Rounded.Check, null, tint = Palette.OnAccent, modifier = Modifier.size(16.dp)) }
}

/** Fila de menú: insignia, título, detalle y algo a la derecha. */
@Composable
fun MenuRow(
    title: String, subtitle: String?, icon: ImageVector, tint: Color, onClick: () -> Unit, modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, tint, 42.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
        }
        Spacer(Modifier.width(8.dp))
        if (trailing != null) trailing() else Icon(Icons.Rounded.KeyboardArrowDown, null, tint = Palette.TextDim, modifier = Modifier.graphicsLayer { rotationZ = -90f })
    }
}

/** Título de tarjeta con insignia y una explicación corta debajo, siempre con el mismo aire. */
@Composable
fun CardHeader(icon: ImageVector, title: String, color: Color, subtitle: String? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon, color, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp)); trailing()
        }
    }
}

/** Aviso de "servidor apagado" con el botón para encenderlo ahí mismo. No se muestra si está en línea. */
@Composable
fun ServerOffBanner(text: String = "Enciéndelo para usar estas opciones", modifier: Modifier = Modifier) {
    val state by ServerManager.state.collectAsState()
    val ctx = LocalContext.current
    AnimatedVisibility(state != ServerState.RUNNING, modifier, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        GlassCard(Modifier.fillMaxWidth(), highlight = Palette.Warn, padding = PaddingValues(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Rounded.PowerSettingsNew, Palette.Warn, 38.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (ServerManager.isActive) state.label else "El servidor está apagado", style = MaterialTheme.typography.titleSmall)
                    Text(if (ServerManager.isActive) "Espera a que esté en línea" else text, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                }
                if (!ServerManager.isActive) SoftButton("Encender", null, { ServerManager.start(ctx) }, tint = Palette.Warn)
            }
        }
    }
}

/** Botones − y + con el número en medio, para niveles y cantidades. */
@Composable
fun Stepper(text: String, onMinus: () -> Unit, onPlus: () -> Unit, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary) {
    Row(modifier.clip(RoundedCornerShape(14.dp)).background(Palette.Edge.copy(alpha = 0.05f)), verticalAlignment = Alignment.CenterVertically) {
        listOf("−" to onMinus, "+" to onPlus).let { (m, p) ->
            Box(Modifier.size(38.dp).clickable(onClick = m.second), contentAlignment = Alignment.Center) { Text(m.first, color = tint, style = MaterialTheme.typography.titleLarge) }
            Text(text, Modifier.width(54.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Box(Modifier.size(38.dp).clickable(onClick = p.second), contentAlignment = Alignment.Center) { Text(p.first, color = tint, style = MaterialTheme.typography.titleLarge) }
        }
    }
}
