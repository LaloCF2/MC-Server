package com.lalocf.cubehost.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.Http
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.tools.Content
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.launch
import java.io.File

/** Navegador dentro de la app: lo que se descarga se reconoce y se instala donde va. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(startUrl: String, title: String, seed: String? = null, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var pageTitle by remember { mutableStateOf(title) }
    var currentUrl by remember { mutableStateOf(startUrl) }
    var canBack by remember { mutableStateOf(false) }
    var canForward by remember { mutableStateOf(false) }
    var downloaded by remember { mutableStateOf<Pair<File, Content.Kind>?>(null) }
    var downloading by remember { mutableStateOf<String?>(null) }

    BackHandler { if (web?.canGoBack() == true) web?.goBack() else onBack() }

    fun startDownload(url: String, ua: String?, disposition: String?, mime: String?) {
        val name = URLUtil.guessFileName(url, disposition, mime).replace(Regex("[^A-Za-z0-9 ._()-]"), "_")
        downloading = name
        AppScope.launch {
            try {
                val dest = File(AppPaths.tmpDir, "web/$name")
                val headers = buildMap {
                    CookieManager.getInstance().getCookie(url)?.let { put("Cookie", it) }
                    ua?.let { put("User-Agent", it) }
                    currentUrl.let { put("Referer", it) }
                }
                Http.download(url, dest, headers = headers)
                downloaded = dest to Content.detect(dest)
            } catch (e: Exception) {
                UiBus.toast("No se pudo descargar: ${e.message}")
            } finally {
                downloading = null
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Surface(color = Palette.CardHi, tonalElevation = 2.dp) {
            Column {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onBack) { Icon(Icons.Rounded.Close, "Cerrar") }
                    Column(Modifier.weight(1f)) {
                        Text(pageTitle, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(currentUrl, style = MaterialTheme.typography.labelSmall, color = Palette.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton({ web?.goBack() }, enabled = canBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
                    IconButton({ web?.goForward() }, enabled = canForward) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, "Adelante") }
                    IconButton({ web?.reload() }) { Icon(Icons.Rounded.Refresh, "Recargar") }
                    IconButton({
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl))) }
                    }) { Icon(Icons.Rounded.OpenInBrowser, "Abrir afuera") }
                }
                if (progress in 1..99) LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth())
                seed?.let { sd ->
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        AssistChip({ copyText(ctx, sd, "Semilla"); UiBus.toast("Semilla copiada: pégala en la casilla de la web") },
                            label = { Text("Semilla: $sd") }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp)) })
                    }
                }
                downloading?.let {
                    Text("Descargando $it… (sigue aunque salgas)", style = MaterialTheme.typography.labelMedium, color = Palette.Info, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }
            }
        }
        AndroidView(
            factory = { c ->
                WebView(c).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    settings.databaseEnabled = true
                    settings.javaScriptCanOpenWindowsAutomatically = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.setSupportMultipleWindows(false)
                    settings.allowContentAccess = true
                    setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
                    isFocusable = true
                    isFocusableInTouchMode = true
                    // Que el mapa reciba los gestos (arrastrar y hacer zoom) y no la app
                    setOnTouchListener { v, e ->
                        if (e.action == android.view.MotionEvent.ACTION_DOWN) { v.parent?.requestDisallowInterceptTouchEvent(true); if (!v.hasFocus()) v.requestFocus() }
                        false
                    }
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val u = request.url
                            return if (u.scheme == "http" || u.scheme == "https") false else {
                                runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, u)) }; true
                            }
                        }

                        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                            currentUrl = url
                        }

                        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                            currentUrl = url; canBack = view.canGoBack(); canForward = view.canGoForward()
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView, newProgress: Int) {
                            progress = newProgress
                        }

                        override fun onReceivedTitle(view: WebView, t: String?) {
                            if (!t.isNullOrBlank()) pageTitle = t
                        }
                    }
                    setDownloadListener { url, ua, disposition, mime, _ ->
                        if (url.startsWith("blob:") || url.startsWith("data:")) {
                            UiBus.toast("Esta web no deja bajar desde aquí: usa \"Abrir afuera\"")
                        } else startDownload(url, ua, disposition, mime)
                    }
                    loadUrl(startUrl)
                    web = this
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }

    DisposableEffect(Unit) { onDispose { web?.destroy() } }

    downloaded?.let { (file, kind) ->
        var working by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!working) downloaded = null },
            containerColor = Palette.CardHi,
            icon = { Icon(Icons.Rounded.DownloadDone, null, tint = Palette.Ok) },
            title = { Text("Se descargó: ${kind.label}") },
            text = {
                Column {
                    Text(file.name, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        when (kind) {
                            Content.Kind.PLUGIN -> "Se pone en la carpeta de plugins del servidor."
                            Content.Kind.DATAPACK -> "Se pone en el mundo \"${Content.levelName}\" (agrega recetas, estructuras o terreno nuevo)."
                            Content.Kind.BEDROCK_PACK -> "Geyser se lo manda a los jugadores de Bedrock al entrar."
                            Content.Kind.BEDROCK_ADDON -> "Se usan los paquetes de texturas. Los de comportamiento no funcionan en un servidor de Java."
                            Content.Kind.JAVA_WORLD -> "Reemplaza el mundo \"${Content.levelName}\". Antes se hace un respaldo del actual."
                            Content.Kind.BEDROCK_WORLD -> "Se convierte a Java con la versión de tu servidor; después lo pones desde el Convertidor."
                            else -> "No se sabe qué es; se guarda en Archivos → descargas."
                        },
                        style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
                    )
                    if (working) {
                        Spacer(Modifier.height(10.dp)); LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !working, onClick = {
                    working = true
                    AppScope.launch {
                        try {
                            UiBus.toast(Content.install(file, kind))
                        } catch (e: Exception) {
                            UiBus.toast(e.message ?: "No se pudo instalar")
                        } finally {
                            working = false; downloaded = null; file.delete()
                        }
                    }
                }) { Text(if (kind == Content.Kind.UNKNOWN || kind == Content.Kind.SKIN) "Guardar" else "Instalar") }
            },
            dismissButton = { TextButton(enabled = !working, onClick = { downloaded = null; file.delete() }) { Text("Cancelar") } },
        )
    }
}
