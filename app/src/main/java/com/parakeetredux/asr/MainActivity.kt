package com.parakeetredux.asr

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.parakeetredux.asr.data.UserSettings
import com.parakeetredux.asr.navigation.AppNavigation
import com.parakeetredux.asr.ui.theme.ParakeetReduxTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as ParakeetApplication).container
        setContent {
            val settings by appContainer.settingsRepository.settingsFlow
                .collectAsStateWithLifecycle(initialValue = UserSettings())
            ParakeetReduxTheme(themeMode = settings.themeMode) {
                AppNavigation(container = appContainer)
            }
        }
    }
}
