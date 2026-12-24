package com.lalocf.cubehost

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.ui.AppRoot
import com.lalocf.cubehost.ui.theme.CubeTheme
import com.lalocf.cubehost.ui.theme.useDark

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) com.lalocf.cubehost.ui.screens.RemoteInbox.offer(intent?.dataString)
        setContent {
            val s by Settings.state.collectAsState()
            val dark = useDark(s.themeMode)
            SideEffect {
                // Íconos de la barra de estado oscuros en modo claro y claros en modo oscuro
                val c = WindowCompat.getInsetsController(window, window.decorView)
                c.isAppearanceLightStatusBars = !dark
                c.isAppearanceLightNavigationBars = !dark
            }
            CubeTheme(s.accent, s.themeMode) { AppRoot() }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        com.lalocf.cubehost.ui.screens.RemoteInbox.offer(intent.dataString)
    }

    override fun onResume() {
        super.onResume()
        // Volver a revisar batería, notificaciones y red al regresar de los ajustes del teléfono
        UiBus.resumeTick.value++
    }
}
