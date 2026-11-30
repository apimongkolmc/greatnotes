package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.greatnotes.GreatnotesApp
import com.example.greatnotes.GreatnotesApplication
import com.example.greatnotes.core.storage.GreatnotesSettings
import com.example.ui.theme.GreatnotesTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val container = (application as GreatnotesApplication).container

    setContent {
      val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(
        initialValue = GreatnotesSettings(),
      )
      GreatnotesTheme(
        themeMode = settings.themeMode,
        dynamicColor = settings.dynamicColorEnabled,
        designStyle = settings.materialDesignStyle,
      ) {
        GreatnotesApp(container = container)
      }
    }
  }
}
