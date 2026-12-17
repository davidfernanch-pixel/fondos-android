package com.fondos.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.fondos.app.MainViewModel
import com.fondos.app.data.RotationSettings
import com.fondos.app.data.SettingsStore
import com.fondos.app.data.ThemeWithCount
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: MainViewModel,
    snackbar: SnackbarHostState,
    onOpenTheme: (Long) -> Unit,
    onOpenRotation: () -> Unit,
) {
    val themes by vm.themes.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val todayMood by vm.todayMood.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Mis fondos") }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreate = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Nuevo tema") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val list = themes
        if (list == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 96.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                RotationCard(settings, todayMood, list, onOpenRotation, vm::rotateNow, vm::openMoodPicker)
            }
            if (list.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        "Aún no tienes temas",
                        "Crea un tema (por ejemplo «Montaña» o «Minimalista») y añade tus fondos favoritos.",
                    )
                }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "Temas",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(list, key = { it.theme.id }) { item ->
                    ThemeCard(item, onClick = { onOpenTheme(item.theme.id) })
                }
            }
        }
    }

    if (showCreate) {
        NameDialog(
            title = "Nuevo tema",
            initial = "",
            confirmLabel = "Crear",
            onDismiss = { showCreate = false },
            onConfirm = { name ->
                showCreate = false
                vm.createTheme(name, onOpenTheme)
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RotationCard(
    settings: RotationSettings,
    todayMood: Long?,
    themes: List<ThemeWithCount>,
    onConfigure: () -> Unit,
    onRotateNow: () -> Unit,
    onChooseMood: () -> Unit,
) {
    fun name(id: Long) = themes.firstOrNull { it.theme.id == id }?.theme?.name

    val status = if (!settings.enabled) {
        "Desactivada"
    } else {
        val parts = buildList {
            name(settings.homeThemeId)?.let { add("Inicio: $it") }
            when {
                settings.lockThemeId == SettingsStore.SAME_AS_HOME && settings.homeThemeId > 0 ->
                    add("Bloqueo: igual")
                settings.lockThemeId > 0 -> name(settings.lockThemeId)?.let { add("Bloqueo: $it") }
            }
        }
        if (parts.isEmpty()) "Activa, pero sin tema elegido"
        else "Cada ${intervalLabel(settings.intervalMinutes)} · " + parts.joinToString(" · ")
    }

    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Rotación automática", style = MaterialTheme.typography.titleMedium)
            Text(
                status,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            todayMood?.let { name(it) }?.let { mood ->
                Text(
                    "Mood de hoy: $mood",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            FlowRow(
                Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = onConfigure) { Text("Configurar") }
                TextButton(onClick = onRotateNow) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Text("Cambiar ahora", Modifier.padding(start = 6.dp))
                }
                if (themes.any { it.wallpaperCount > 0 }) {
                    TextButton(onClick = onChooseMood) { Text("Elegir mood") }
                }
            }
        }
    }
}

@Composable
private fun ThemeCard(item: ThemeWithCount, onClick: () -> Unit) {
    Card(onClick = onClick) {
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f)) {
            if (item.coverPath != null) {
                AsyncImage(
                    model = File(item.coverPath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))
                    )
                    .padding(12.dp),
            ) {
                val textColor = if (item.coverPath != null) Color.White else MaterialTheme.colorScheme.onSurface
                Text(
                    item.theme.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (item.wallpaperCount == 1) "1 fondo" else "${item.wallpaperCount} fondos",
                    style = MaterialTheme.typography.bodySmall,
                    color = textColor.copy(alpha = 0.85f),
                )
            }
        }
    }
}
