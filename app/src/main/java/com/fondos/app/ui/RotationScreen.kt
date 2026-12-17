package com.fondos.app.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fondos.app.MainViewModel
import com.fondos.app.data.SettingsStore
import java.util.Locale

private val INTERVALS = listOf(15L, 30L, 60L, 180L, 360L, 720L, 1440L)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RotationScreen(vm: MainViewModel, snackbar: SnackbarHostState, onBack: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val themes = vm.themes.collectAsStateWithLifecycle().value.orEmpty()
    val themeOptions = themes.map { it.theme.id to "${it.theme.name} (${it.wallpaperCount})" }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Rotación automática") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Cambiar el fondo automáticamente", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (settings.enabled) "Activada" else "Desactivada",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.enabled,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(enabled = on) } },
                    )
                }
            }

            Section("Pantalla de inicio") {
                OptionPicker(
                    selected = settings.homeThemeId,
                    options = listOf(SettingsStore.NONE to "No cambiar") + themeOptions,
                    onSelect = { id -> vm.updateSettings { it.copy(homeThemeId = id) } },
                )
            }

            Section("Pantalla de bloqueo") {
                OptionPicker(
                    selected = settings.lockThemeId,
                    options = listOf(
                        SettingsStore.SAME_AS_HOME to "Mismo fondo que en inicio",
                        SettingsStore.NONE to "No cambiar",
                    ) + themeOptions,
                    onSelect = { id -> vm.updateSettings { it.copy(lockThemeId = id) } },
                )
            }

            Section("Cada cuánto") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    INTERVALS.forEach { minutes ->
                        FilterChip(
                            selected = settings.intervalMinutes == minutes,
                            onClick = { vm.updateSettings { it.copy(intervalMinutes = minutes) } },
                            label = { Text(intervalLabel(minutes)) },
                        )
                    }
                }
            }

            Section("Orden") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.shuffle,
                        onClick = { vm.updateSettings { it.copy(shuffle = true) } },
                        label = { Text("Aleatorio") },
                    )
                    FilterChip(
                        selected = !settings.shuffle,
                        onClick = { vm.updateSettings { it.copy(shuffle = false) } },
                        label = { Text("En orden") },
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Solo mientras se carga", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Para ahorrar batería",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.onlyWhileCharging,
                    onCheckedChange = { on -> vm.updateSettings { it.copy(onlyWhileCharging = on) } },
                )
            }

            Button(onClick = vm::rotateNow, modifier = Modifier.fillMaxWidth()) {
                Text("Cambiar ahora")
            }

            Text(
                "Android agrupa estas tareas para ahorrar batería, así que el cambio puede " +
                    "retrasarse unos minutos respecto al intervalo elegido.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            MoodSection(vm)
        }
    }
}

@Composable
private fun MoodSection(vm: MainViewModel) {
    val context = LocalContext.current
    val mood by vm.moodSettings.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            vm.updateMoodSettings { it.copy(enabled = true) }
        } else {
            vm.showMessage("Para preguntarte cada mañana necesito permiso para mostrar notificaciones")
        }
    }

    fun enable() {
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            vm.updateMoodSettings { it.copy(enabled = true) }
        }
    }

    Section("Mood del día") {
        Text(
            "Cada tema es un mood. El que elijas pasa a ser el tema de la rotación y el fondo cambia al momento.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Preguntarme cada mañana",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = mood.enabled,
                onCheckedChange = { on ->
                    if (on) enable() else vm.updateMoodSettings { it.copy(enabled = false) }
                },
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Hora del aviso", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            OutlinedButton(
                onClick = {
                    TimePickerDialog(
                        context,
                        { _, hour, minute -> vm.updateMoodSettings { it.copy(hour = hour, minute = minute) } },
                        mood.hour,
                        mood.minute,
                        DateFormat.is24HourFormat(context),
                    ).show()
                },
            ) {
                Text("%02d:%02d".format(Locale.ROOT, mood.hour, mood.minute))
            }
        }
        Button(onClick = vm::openMoodPicker, modifier = Modifier.fillMaxWidth()) {
            Text("Elegir mood ahora")
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

@Composable
private fun OptionPicker(
    selected: Long,
    options: List<Pair<Long, String>>,
    onSelect: (Long) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = options.firstOrNull { it.first == selected }?.second ?: "No cambiar"
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(label)
            Spacer(Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (id, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = { expanded = false; onSelect(id) },
                )
            }
        }
    }
}
