package com.lalocf.cubehost.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Fmt
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.ui.components.ConfirmDialog
import com.lalocf.cubehost.ui.components.EmptyState
import com.lalocf.cubehost.ui.components.InputDialog
import com.lalocf.cubehost.ui.components.Pill
import com.lalocf.cubehost.ui.components.ScreenHeader
import com.lalocf.cubehost.ui.theme.Mono
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val TEXT_EXT = setOf("txt", "yml", "yaml", "json", "properties", "toml", "conf", "cfg", "log", "md", "csv", "mcmeta", "sk", "js", "ini", "xml")

fun isTextFile(f: File) = f.extension.lowercase() in TEXT_EXT || f.name == "eula.txt"

private fun iconFor(f: File): ImageVector = when {
    f.isDirectory -> Icons.Rounded.Folder
    f.extension == "jar" -> Icons.Rounded.Extension
    f.extension in setOf("png", "jpg", "jpeg", "webp") -> Icons.Rounded.Image
    isTextFile(f) -> Icons.Rounded.Code
    else -> Icons.AutoMirrored.Rounded.InsertDriveFile
}

@Composable
fun FilesScreen(onBack: () -> Unit, onEdit: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val root = AppPaths.serverDir
    var dir by remember { mutableStateOf(root) }
    var tick by remember { mutableIntStateOf(0) }
    var menuFor by remember { mutableStateOf<File?>(null) }
    var renameFor by remember { mutableStateOf<File?>(null) }
    var deleteFor by remember { mutableStateOf<File?>(null) }
    var newFolder by remember { mutableStateOf(false) }
    var exportFor by remember { mutableStateOf<File?>(null) }

    BackHandler(enabled = dir != root) { dir = dir.parentFile ?: root }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    var name = "archivo"
                    ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (i >= 0 && c.moveToFirst()) name = c.getString(i)
                    }
                    ctx.contentResolver.openInputStream(uri)?.use { ins -> File(dir, name).outputStream().use { ins.copyTo(it) } }
                }
                tick++; UiBus.toast("Archivo copiado")
            } catch (e: Exception) {
                UiBus.toast("Error: ${e.message}")
            }
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri: Uri? ->
        val f = exportFor
        if (uri != null && f != null && f.isFile) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
                }
                UiBus.toast("Exportado")
            } catch (e: Exception) {
                UiBus.toast("Error: ${e.message}")
            }
        }
        exportFor = null
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Archivos", subtitle = "Carpeta del servidor", onBack = { if (dir != root) dir = dir.parentFile ?: root else onBack() }) {
            IconButton(onClick = { newFolder = true }) { Icon(Icons.Rounded.CreateNewFolder, "Nueva carpeta") }
            IconButton(onClick = { importer.launch(arrayOf("*/*")) }) { Icon(Icons.Rounded.FileUpload, "Importar") }
        }
        // Ruta tipo migas de pan
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val parts = mutableListOf(root)
            var cur = dir
            val chain = mutableListOf<File>()
            while (cur != root && cur.path.startsWith(root.path)) {
                chain.add(0, cur); cur = cur.parentFile ?: break
            }
            parts += chain
            parts.forEachIndexed { i, f ->
                if (i > 0) Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box(Modifier.clip(RoundedCornerShape(10.dp)).clickable { dir = f }.padding(horizontal = 6.dp, vertical = 4.dp)) {
                    Text(
                        if (f == root) "servidor" else f.name,
                        color = if (f == dir) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
        AnimatedContent(
            dir,
            transitionSpec = {
                val deeper = targetState.path.length > initialState.path.length
                (slideInHorizontally { if (deeper) it / 4 else -it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { if (deeper) -it / 6 else it / 6 } + fadeOut())
            },
            label = "dir",
            modifier = Modifier.weight(1f),
        ) { d ->
            val files = remember(d, tick) {
                (d.listFiles()?.toList() ?: emptyList()).sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
            }
            if (files.isEmpty()) {
                EmptyState(Icons.Rounded.FolderOpen, "Carpeta vacía", "Puedes importar archivos con el botón de arriba.")
            } else LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 40.dp)) {
                items(files, key = { it.path }) { f ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                when {
                                    f.isDirectory -> dir = f
                                    isTextFile(f) && f.length() < 2_000_000 -> onEdit(f.path)
                                    else -> menuFor = f
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val ic = iconFor(f)
                        Box(
                            Modifier.size(38.dp).clip(RoundedCornerShape(11.dp))
                                .background((if (f.isDirectory) Palette.Warn else MaterialTheme.colorScheme.primary).copy(alpha = 0.13f)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(ic, null, tint = if (f.isDirectory) Palette.Warn else MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(f.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (f.isDirectory) "${f.list()?.size ?: 0} elementos" else "${Fmt.bytes(f.length())} · ${Fmt.ago(f.lastModified())}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Box {
                            IconButton(onClick = { menuFor = f }) { Icon(Icons.Rounded.MoreVert, "Opciones") }
                            DropdownMenu(expanded = menuFor == f, onDismissRequest = { menuFor = null }, containerColor = Palette.CardHi) {
                                if (isTextFile(f)) DropdownMenuItem(text = { Text("Editar") }, leadingIcon = { Icon(Icons.Rounded.Code, null) }, onClick = { menuFor = null; onEdit(f.path) })
                                DropdownMenuItem(text = { Text("Renombrar") }, leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) }, onClick = { menuFor = null; renameFor = f })
                                if (f.isFile) DropdownMenuItem(text = { Text("Exportar") }, leadingIcon = { Icon(Icons.Rounded.FileDownload, null) }, onClick = {
                                    menuFor = null; exportFor = f; exporter.launch(f.name)
                                })
                                DropdownMenuItem(text = { Text("Borrar", color = Palette.Bad) }, leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = Palette.Bad) }, onClick = { menuFor = null; deleteFor = f })
                            }
                        }
                    }
                }
            }
        }
    }

    if (newFolder) InputDialog("Nueva carpeta", "Nombre", confirm = "Crear", onConfirm = { File(dir, it).mkdirs(); tick++ }, onDismiss = { newFolder = false })
    renameFor?.let { f ->
        InputDialog("Renombrar", "Nuevo nombre", initial = f.name, confirm = "Renombrar", onConfirm = {
            if (!f.renameTo(File(f.parentFile, it))) UiBus.toast("No se pudo renombrar")
            tick++
        }, onDismiss = { renameFor = null })
    }
    deleteFor?.let { f ->
        ConfirmDialog("¿Borrar ${f.name}?", if (f.isDirectory) "Se borrará la carpeta con todo su contenido." else "Esta acción no se puede deshacer.",
            confirm = "Borrar", danger = true, onConfirm = { f.deleteRecursively(); tick++ }, onDismiss = { deleteFor = null })
    }
}

@Composable
fun EditorScreen(path: String, onBack: () -> Unit) {
    val file = remember { File(path) }
    val original = remember { try { file.readText() } catch (e: Exception) { "" } }
    var text by remember { mutableStateOf(original) }
    var confirmExit by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(original) }
    val changed = text != saved

    BackHandler(enabled = changed) { confirmExit = true }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenHeader(file.name, subtitle = if (changed) "Cambios sin guardar" else file.parentFile?.name, onBack = { if (changed) confirmExit = true else onBack() }) {
            if (changed) Pill("editado", color = Palette.Warn)
            IconButton(onClick = {
                try {
                    file.writeText(text); saved = text; UiBus.toast("Guardado")
                } catch (e: Exception) {
                    UiBus.toast("Error: ${e.message}")
                }
            }, enabled = changed) { Icon(Icons.Rounded.Save, "Guardar") }
        }
        val lines = remember(text) { text.count { it == '\n' } + 1 }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 12.dp)
                .navigationBarsPadding()
                .clip(RoundedCornerShape(18.dp))
                .background(androidx.compose.ui.graphics.Color(0xE6070A0E))
        ) {
            Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                Text(
                    (1..lines).joinToString("\n"),
                    modifier = Modifier.padding(start = 10.dp, end = 8.dp),
                    style = TextStyle(fontFamily = Mono, fontSize = 13.sp, lineHeight = 19.sp, color = Palette.TextDim.copy(alpha = 0.6f)),
                )
                BasicTextField(
                    text, { text = it },
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                        .padding(end = 12.dp),
                    textStyle = TextStyle(fontFamily = Mono, fontSize = 13.sp, lineHeight = 19.sp, color = Palette.Text),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
    if (confirmExit) {
        ConfirmDialog("¿Salir sin guardar?", "Perderás los cambios que hiciste.", confirm = "Salir", danger = true, onConfirm = onBack, onDismiss = { confirmExit = false })
    }
}
