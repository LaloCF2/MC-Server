package com.lalocf.cubehost.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.repeatOnLifecycle
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.delay

fun stateColor(s: ServerState): Color = when (s) {
    ServerState.RUNNING -> Palette.Ok
    ServerState.STARTING, ServerState.STOPPING -> Palette.Warn
    ServerState.CRASHED -> Palette.Bad
    ServerState.STOPPED -> Color(0xFF64748B)
}

/** Fondo con manchas de color que se mueven lento (estilo aurora). */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val reduced = com.lalocf.cubehost.core.Settings.state.collectAsState().value.reduceMotion
    // Se redibuja 12 veces por segundo y no 60-120: como se mueve lento se ve igual y calienta mucho menos.
    val a = remember { androidx.compose.runtime.mutableFloatStateOf(0.5f) }
    val b = remember { androidx.compose.runtime.mutableFloatStateOf(0.5f) }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    LaunchedEffect(reduced, owner) {
        if (reduced) {
            a.floatValue = 0.5f; b.floatValue = 0.5f
            return@LaunchedEffect
        }
        // Con la app en segundo plano no se dibuja nada
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (true) {
                val t = System.currentTimeMillis()
                a.floatValue = (0.5 - 0.5 * kotlin.math.cos(t % 32_000L / 32_000.0 * 2 * Math.PI)).toFloat()
                b.floatValue = (0.5 - 0.5 * kotlin.math.cos(t % 46_000L / 46_000.0 * 2 * Math.PI)).toFloat()
                delay(83)
            }
        }
    }
    // En modo claro las manchas de color son más suaves
    val k = if (Palette.isDark) 1f else 0.55f
    Box(
        modifier
            .fillMaxSize()
            .background(Palette.Bg)
            .drawBehind {
                val w = size.width
                val h = size.height
                val c1 = Offset(w * (0.1f + 0.6f * a.value), h * (0.05f + 0.15f * b.value))
                val r1 = w * 0.95f
                drawCircle(Brush.radialGradient(listOf(primary.copy(alpha = 0.20f * k), Color.Transparent), c1, r1), r1, c1)
                val c2 = Offset(w * (0.95f - 0.5f * b.value), h * (0.45f + 0.25f * a.value))
                val r2 = w * 0.85f
                drawCircle(Brush.radialGradient(listOf(secondary.copy(alpha = 0.13f * k), Color.Transparent), c2, r2), r2, c2)
                val c3 = Offset(w * (0.2f + 0.3f * b.value), h * (0.95f - 0.1f * a.value))
                drawCircle(Brush.radialGradient(listOf(primary.copy(alpha = 0.08f), Color.Transparent), c3, r2), r2, c3)
            },
        content = content,
    )
}

/** Tarjeta translúcida con borde brillante. Se encoge un poco al tocarla. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(18.dp),
    highlight: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = Spring.StiffnessMediumLow), label = "press")
    val shape = RoundedCornerShape(24.dp)
    val border = Brush.linearGradient(
        listOf(
            (highlight ?: Palette.Edge).copy(alpha = if (highlight != null) 0.55f else if (Palette.isDark) 0.11f else 0.10f),
            Palette.Edge.copy(alpha = 0.02f),
        )
    )
    Column(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        highlight?.copy(alpha = 0.12f) ?: Palette.CardHi.copy(alpha = 0.85f),
                        Palette.Card.copy(alpha = 0.92f),
                    )
                )
            )
            .border(1.dp, border, shape)
            .then(if (onClick != null) Modifier.clickable(interaction, LocalIndication.current, onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** Entrada animada: aparece desde abajo con un pequeño retraso según [index]. */
fun Modifier.enterAnim(index: Int = 0): Modifier = if (com.lalocf.cubehost.core.Settings.current.reduceMotion) this else composed {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index.coerceAtMost(10) * 55L)
        anim.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessLow))
    }
    graphicsLayer {
        alpha = anim.value.coerceIn(0f, 1f)
        translationY = (1f - anim.value) * 36.dp.toPx()
        val s = 0.96f + 0.04f * anim.value
        scaleX = s; scaleY = s
    }
}

@Composable
fun StatusOrb(state: ServerState, modifier: Modifier = Modifier.size(88.dp)) {
    val color by animateColorAsState(stateColor(state), tween(500), label = "orbColor")
    val t = rememberInfiniteTransition(label = "orb")
    val pulse = t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "pulse")
    val spin = t.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "spin")
    val active = state == ServerState.RUNNING
    val busy = state == ServerState.STARTING || state == ServerState.STOPPING
    Canvas(modifier) {
        val r = size.minDimension / 2f
        if (active) {
            for (i in 0..1) {
                val p = (pulse.value + i * 0.5f) % 1f
                drawCircle(color.copy(alpha = (1f - p) * 0.35f), radius = r * (0.45f + 0.55f * p))
            }
        }
        drawCircle(color.copy(alpha = 0.16f), radius = r * 0.56f)
        drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0.6f)), center, r * 0.42f), radius = r * 0.40f)
        drawCircle(Color.White.copy(alpha = 0.28f), radius = r * 0.12f, center = center + Offset(-r * 0.12f, -r * 0.13f))
        if (busy) {
            val d = r * 1.3f
            drawArc(
                color, spin.value, 110f, false,
                topLeft = Offset(center.x - d / 2, center.y - d / 2), size = Size(d, d),
                style = Stroke(width = r * 0.07f, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
fun GradientButton(
    text: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    colors: List<Color>? = null,
) {
    val c = colors ?: listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "btn")
    val alpha by animateFloatAsState(if (enabled) 1f else 0.4f, label = "btnAlpha")
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(c))
            .clickable(interaction, LocalIndication.current, enabled = enabled && !loading, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(loading, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) }, label = "load") { l ->
            if (l) {
                CircularProgressIndicator(Modifier.size(22.dp), color = Palette.OnAccent, strokeWidth = 2.5.dp)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    if (icon != null) {
                        Icon(icon, null, tint = Palette.OnAccent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(text, color = Palette.OnAccent, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun SoftButton(text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, tint: Color = MaterialTheme.colorScheme.primary) {
    if (LocalTiles.current) {
        ActionTile(text, icon, onClick, modifier, enabled, tint); return
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, label = "soft")
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.4f }
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = 0.13f))
            .border(1.dp, tint.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
            .clickable(interaction, LocalIndication.current, enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
            if (text.isNotEmpty()) Spacer(Modifier.width(6.dp))
        }
        if (text.isNotEmpty()) Text(text, color = tint, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Pill(text: String, icon: ImageVector? = null, color: Color = MaterialTheme.colorScheme.primary, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.13f))
            .border(1.dp, color.copy(alpha = 0.28f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = color, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(text, color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
fun IconBadge(icon: ImageVector, color: Color, size: Dp = 42.dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(Brush.linearGradient(listOf(color.copy(alpha = 0.30f), color.copy(alpha = 0.10f)))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(size * 0.52f))
    }
}

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = if (onBack != null) 6.dp else 20.dp, end = 10.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        actions()
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text.uppercase(), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}

@Composable
fun Sparkline(values: List<Float>, color: Color, modifier: Modifier = Modifier, maxValue: Float? = null) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val max = (maxValue ?: (values.maxOrNull() ?: 1f)).coerceAtLeast(0.0001f)
        val stepX = size.width / (values.size - 1)
        val line = Path()
        val fill = Path()
        values.forEachIndexed { i, v ->
            val x = i * stepX
            val y = size.height - (v / max).coerceIn(0f, 1f) * size.height * 0.88f - 2f
            if (i == 0) {
                line.moveTo(x, y); fill.moveTo(x, size.height); fill.lineTo(x, y)
            } else {
                line.lineTo(x, y); fill.lineTo(x, y)
            }
        }
        fill.lineTo(size.width, size.height)
        fill.close()
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), Color.Transparent)))
        drawPath(line, color, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun ProgressBar(progress: Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val indeterminate = progress < 0f
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), tween(300), label = "prog")
    val t = rememberInfiniteTransition(label = "indet")
    val x = t.animateFloat(-0.4f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "x")
    Box(
        modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.15f))
            .drawBehind {
                if (indeterminate) {
                    val w = size.width * 0.4f
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, color, Color.Transparent), startX = x.value * size.width, endX = x.value * size.width + w),
                        topLeft = Offset(x.value * size.width, 0f), size = Size(w, size.height),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                    )
                } else {
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(color.copy(alpha = 0.7f), color)),
                        size = Size(size.width * p, size.height),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                    )
                }
            }
    )
}

/** Pestañas tipo píldora con indicador que se desliza. */
@Composable
fun SegmentedTabs(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.Card)
            .border(1.dp, Palette.Edge.copy(alpha = 0.06f), RoundedCornerShape(16.dp))
            .padding(4.dp)
    ) {
        val itemW = maxWidth / options.size
        val offset by animateDpAsState(itemW * selected, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow), label = "seg")
        Box(
            Modifier
                .offset(x = offset)
                .width(itemW)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f), MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f))))
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, label ->
                val col by animateColorAsState(if (i == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, label = "segc")
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = col, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun SettingSwitch(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked, onCheckedChange = onChange, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary, checkedThumbColor = Palette.OnAccent),
        )
    }
}

@Composable
fun SettingSlider(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onChange: (Float) -> Unit,
    onDone: () -> Unit = {},
    subtitle: String? = null,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            AnimatedContent(valueLabel, transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(150)) }, label = "sv") {
                Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps, onValueChangeFinished = onDone)
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, subtitle: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val t = rememberInfiniteTransition(label = "float")
        val y = t.animateFloat(-4f, 4f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "y")
        Box(Modifier.graphicsLayer { translationY = y.value * density }) {
            IconBadge(icon, MaterialTheme.colorScheme.primary, 64.dp)
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(14.dp)); action()
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String = "Aceptar",
    danger: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.CardHi,
        title = { Text(title) },
        text = { Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirm, color = if (danger) Palette.Bad else MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun InputDialog(
    title: String,
    label: String,
    initial: String = "",
    confirm: String = "Aceptar",
    singleLine: Boolean = true,
    extra: (@Composable () -> Unit)? = null,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.CardHi,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(text, { text = it }, label = { Text(label) }, singleLine = singleLine, modifier = Modifier.fillMaxWidth())
                extra?.invoke()
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text.trim()); onDismiss() }, enabled = text.isNotBlank()) {
                Text(confirm, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun GradientText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        style = style.copy(brush = Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary))),
    )
}

@Composable
fun StatTile(icon: ImageVector, label: String, value: String, color: Color, modifier: Modifier = Modifier, extra: (@Composable () -> Unit)? = null) {
    GlassCard(modifier, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, color, 34.dp)
            Spacer(Modifier.width(10.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Spacer(Modifier.height(10.dp))
        AnimatedContent(value, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(220)) }, label = "stat") {
            Text(it, style = MaterialTheme.typography.titleLarge, maxLines = 1)
        }
        extra?.invoke()
    }
}
