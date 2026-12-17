package com.fondos.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.fondos.app.ui.FondosApp
import com.fondos.app.ui.FondosTheme
import com.fondos.app.wallpaper.MoodManager

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            FondosTheme {
                FondosApp(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // El mood puede haberse cambiado desde la notificación con la app en segundo plano.
        vm.refresh()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(MoodManager.EXTRA_OPEN_MOOD_PICKER, false) == true) {
            intent.removeExtra(MoodManager.EXTRA_OPEN_MOOD_PICKER)
            vm.openMoodPicker()
        }
    }
}
