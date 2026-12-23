package com.fondos.app.ui

import android.Manifest
import android.app.TimePickerDialog
import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fondos.app.MainViewModel
import com.fondos.app.data.RotationSettings
import com.fondos.app.data.SettingsStore
import com.fondos.app.wallpaper.LiveWallpaperStore
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val INTERVALS = listOf(15L, 30L, 60L, 180L, 360L, 720L, 1440L)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RotationScreen(vm: MainViewModel, snackbar: SnackbarHostState, onBack: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val nextRotationAt by vm.nextRotationAt.collectAsStateWithLifecycle()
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
                // En pantallas anchas, una columna centrada se lee mejor que los controles estirados.
                .wrapContentWidth()
                .widthIn(max = 640.dp)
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
                            if (settings.enabled && nextRotationAt > 0) {
                                val paused = settings.isPausedAt(System.currentTimeMillis())
                                (if (paused) "En pausa · vuelve " else "Próximo cambio: ") + whenLabel(nextRotationAt)
                            } else {
                                "Desactivada"
                            },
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

            if (isTablet()) {
                LiveWallpaperSection(vm)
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

            PauseSection(vm, settings)

            Button(onClick = vm::rotateNow, modifier = Modifier.fillMaxWidth()) {
                Text("Cambiar ahora")
            }

            MoodSection(vm)
        }
    }
}

@Composable
private fun LiveWallpaperSection(vm: MainViewModel) {
    val context = LocalContext.current
    val liveStatus by vm.liveStatus.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var opening by remember { mutableStateOf(false) }

    fun activate() {
        if (opening) return
        opening = true
        scope.launch {
            try {
                if (vm.prepareLiveWallpaper()) {
                    openLiveWallpaperPicker(context, vm::showMessage)
                }
            } finally {
                opening = false
            }
        }
    }

    Section("Adaptar al girar") {
        if (liveStatus.active) {
            Column {
                Text("Activado", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (liveStatus.lockCovered) {
                        "También en la pantalla de bloqueo"
                    } else {
                        "En la pantalla de bloqueo se usa la imagen normal"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(onClick = ::activate, enabled = !opening) {
                Text("Volver a activar")
            }
        } else {
            Text(
                "Centra la foto en cada postura y usa una horizontal o una vertical según gires la tablet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = ::activate, enabled = !opening) {
                Text("Activar")
            }
        }
    }
}

/** Abre la vista previa del fondo animado sin consultar resolveActivity (visibilidad de paquetes). */
private fun openLiveWallpaperPicker(context: Context, onError: (String) -> Unit) {
    val changeIntent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
        WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
        LiveWallpaperStore.component(context),
    )
    try {
        context.startActivity(changeIntent)
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
        } catch (_: ActivityNotFoundException) {
            onError("Este dispositivo no permite activar fondos animados")
        }
    }
}

@Composable
private fun PauseSection(vm: MainViewModel, settings: RotationSettings) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Pausar en un horario", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Sin cambios automáticos en esas horas, para no gastar batería",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.pauseEnabled,
                onCheckedChange = { on -> vm.updateSettings { it.copy(pauseEnabled = on) } },
            )
        }
        if (settings.pauseEnabled) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("De", style = MaterialTheme.typography.bodyMedium)
                TimeButton(settings.pauseStart / 60, settings.pauseStart % 60) { h, m ->
                    vm.updateSettings { it.copy(pauseStart = h * 60 + m) }
                }
                Text("a", style = MaterialTheme.typography.bodyMedium)
                TimeButton(settings.pauseEnd / 60, settings.pauseEnd % 60) { h, m ->
                    vm.updateSettings { it.copy(pauseEnd = h * 60 + m) }
                }
            }
            if (settings.pauseStart == settings.pauseEnd) {
                Text(
                    "Elige dos horas distintas para que haya pausa.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/** Botón con una hora que abre el selector al pulsarlo. */
@Composable
private fun TimeButton(hour: Int, minute: Int, onPick: (Int, Int) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(
        onClick = {
            TimePickerDialog(
                context,
                { _, h, m -> onPick(h, m) },
                hour,
                minute,
                DateFormat.is24HourFormat(context),
            ).show()
        },
    ) {
        Text("%02d:%02d".format(Locale.ROOT, hour, minute))
    }
}

@Composable
private fun MoodSection(vm: MainViewModel) {
    val context = LocalContext.current
    val mood by vm.moodSettings.collectAsStateWithLifecycle()
    val nextReminderAt by vm.nextReminderAt.collectAsStateWithLifecycle()
    val canNotify by vm.canNotify.collectAsStateWithLifecycle()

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
            Column(Modifier.weight(1f)) {
                Text("Preguntarme cada mañana", style = MaterialTheme.typography.titleSmall)
                if (mood.enabled && canNotify && nextReminderAt > 0) {
                    Text(
                        "Próximo aviso: ${whenLabel(nextReminderAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Switch(
                checked = mood.enabled,
                onCheckedChange = { on ->
                    if (on) enable() else vm.updateMoodSettings { it.copy(enabled = false) }
                },
            )
        }
        if (mood.enabled && !canNotify) {
            Text(
                "Las notificaciones de Fondos están bloqueadas, así que el aviso no puede llegarte.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            OutlinedButton(
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    )
                },
            ) {
                Text("Permitir notificaciones")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Hora del aviso", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TimeButton(mood.hour, mood.minute) { h, m ->
                vm.updateMoodSettings { it.copy(hour = h, minute = m) }
            }
        }
        Button(onClick = vm::openMoodPicker, modifier = Modifier.fillMaxWidth()) {
            Text("Elegir mood ahora")
        }
    }
}

/** "hoy a las 14:30", "mañana a las 09:00"… */
private fun whenLabel(atMillis: Long): String {
    val at = Instant.ofEpochMilli(atMillis).atZone(ZoneId.systemDefault())
    val day = when (at.toLocalDate()) {
        LocalDate.now() -> "hoy"
        LocalDate.now().plusDays(1) -> "mañana"
        else -> at.format(DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT))
    }
    return "$day a las ${at.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))}"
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
