package com.lalocf.cubehost.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import com.lalocf.cubehost.ui.components.SoftChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.core.Http
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.tools.Skins
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun SkinBox(title: String, bmp: Bitmap?, loading: Boolean, note: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(120.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Terminal),
            contentAlignment = Alignment.Center,
        ) {
            when {
                bmp != null -> Image(
                    bmp.asImageBitmap(), title, Modifier.fillMaxSize().padding(6.dp),
                    contentScale = ContentScale.Fit, filterQuality = FilterQuality.None,
                )
                loading -> CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.dp)
                else -> Text("Sin imagen", style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(title, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        Text(note, style = MaterialTheme.typography.labelSmall, color = Palette.TextDim, textAlign = TextAlign.Center)
    }
}

/** La skin que eligió en Bedrock contra la que tiene en Java. */
@Composable
fun SkinCompare(name: String) {
    val info = remember(name) { Skins.skinOf(name) }
    var bedrock by remember { mutableStateOf<Bitmap?>(null) }
    var java by remember { mutableStateOf<Bitmap?>(null) }
    var loadingJava by remember { mutableStateOf(true) }
    LaunchedEffect(info) {
        bedrock = withContext(Dispatchers.IO) { info?.png?.let { runCatching { BitmapFactory.decodeFile(it.path) }.getOrNull() } }
        java = withContext(Dispatchers.IO) {
            info?.xuid?.let { Skins.javaTextureUrl(it) }?.let { url -> runCatching { Http.bytes(url).let { b -> BitmapFactory.decodeByteArray(b, 0, b.size) } }.getOrNull() }
        }
        loadingJava = false
    }
    if (info == null) {
        Text(
            "Todavía no hay datos de su skin. Se guardan cuando entra con las skins con accesorios activadas.",
            style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
        )
        return
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        SkinBox(
            "La que eligió", bedrock, false,
            if (info.persona) "Creador de personajes · ${info.pieces} piezas" else "Skin clásica ${info.width}x${info.height}",
            Modifier.weight(1f),
        )
        SkinBox(
            "La que tiene en Java", java, loadingJava,
            if (java == null && !loadingJava) "La API de GeyserMC no tiene" else "La ven los de Java y los plugins",
            Modifier.weight(1f),
        )
    }
    Spacer(Modifier.height(8.dp))
    Text(
        if (Skins.relayInstalled && Skins.relayMode != "off")
            "Los de Bedrock lo ven con \"La que eligió\" (con accesorios). Si no, toca Recargar."
        else
            "Activa \"Skins con accesorios\" en Arreglar skins para que los de Bedrock lo vean con \"La que eligió\".",
        style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
    )
}

/** Elegir cómo se pasan las skins de Bedrock. */
@Composable
fun SkinRelayChooser() {
    var mode by remember { mutableStateOf(Skins.relayMode) }
    Text("Skins con accesorios", style = MaterialTheme.typography.titleSmall)
    Text(
        "La extensión CubeHost Skins manda la skin de cada jugador de Bedrock tal cual a los demás de Bedrock, con ropa, peinados y accesorios, " +
            "como en los servidores de Bedrock. Los de Java siguen viendo la versión normal.",
        style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
    )
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("all" to "Todas", "persona" to "Solo con accesorios", "off" to "Apagado").forEach { (id, label) ->
            SoftChip(mode == id, { mode = id; UiBus.toast(Skins.setRelayMode(id)) }, label = { Text(label) })
        }
    }
}
