package com.fondos.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fondos.app.MainViewModel

/** Navegación sencilla entre las tres pantallas de la app. */
@Composable
fun FondosApp(vm: MainViewModel = viewModel()) {
    var openThemeId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showRotation by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    val showMoodPicker by vm.showMoodPicker.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }

    if (showMoodPicker) MoodPickerSheet(vm)

    val themeId = openThemeId
    when {
        showRotation -> {
            BackHandler { showRotation = false }
            RotationScreen(vm, snackbar, onBack = { showRotation = false })
        }
        themeId != null -> {
            BackHandler { openThemeId = null }
            ThemeScreen(
                vm = vm,
                themeId = themeId,
                snackbar = snackbar,
                onBack = { openThemeId = null },
            )
        }
        else -> HomeScreen(
            vm = vm,
            snackbar = snackbar,
            onOpenTheme = { openThemeId = it },
            onOpenRotation = { showRotation = true },
        )
    }
}
