package com.lalocf.cubehost

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.ui.AppRoot
import com.lalocf.cubehost.ui.theme.CubeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val s by Settings.state.collectAsState()
            CubeTheme(s.accent) { AppRoot() }
        }
    }
}
