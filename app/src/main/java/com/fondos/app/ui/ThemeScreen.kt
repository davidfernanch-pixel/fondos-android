package com.fondos.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fondos.app.MainViewModel
import com.fondos.app.data.WallpaperEntity
import com.fondos.app.data.Framing
import com.fondos.app.wallpaper.WallpaperSetter
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeScreen(
    vm: MainViewModel,
    themeId: Long,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
) {
    val themes by vm.themes.collectAsStateWithLifecycle()
    val wallpapers by remember(themeId) { vm.wallpapers(themeId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val importing by vm.importing.collectAsStateWithLifecycle()

    val theme = themes?.firstOrNull { it.theme.id == themeId }?.theme
    // Si el tema ya no existe (p. ej. se acaba de borrar), volvemos atrás.
    LaunchedEffect(themes, theme) {
        if (themes != null && theme == null) onBack()
    }
    if (theme == null) return

    val aspectRatio = wallpaperAspectRatio()
    var menuOpen by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<WallpaperEntity?>(null) }
    // Fondo que se está viendo a pantalla completa.
    var viewingId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Foto que se está ajustando a la pantalla. El ajuste es para una sola postura y para el fondo normal.
    var adjustingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val live by vm.liveStatus.collectAsStateWithLifecycle()
    val framings by vm.framings.collectAsStateWithLifecycle()
    val canAdjust = !isTablet() && !live.homeLive && !live.lockLive

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
    ) { uris -> vm.importImages(themeId, uris) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(theme.name) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás")
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Más opciones")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Rotar este tema") },
                                leadingIcon = { Icon(Icons.Default.Refresh, null) },
                                onClick = {
                                    menuOpen = false
                                    vm.useThemeForRotation(theme.id, theme.name)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Renombrar") },
                                onClick = { menuOpen = false; renaming = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Eliminar tema") },
                                onClick = { menuOpen = false; confirmDelete = true },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Añadir fondos") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (wallpapers.isEmpty()) {
                EmptyState(
                    "Este tema está vacío",
                    "Pulsa «Añadir fondos» para elegir imágenes de tu galería.",
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (aspectRatio > 1f) 220.dp else if (isTablet()) 150.dp else 110.dp),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 8.dp,
                        bottom = padding.calculateBottomPadding() + 96.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(wallpapers, key = { it.id }) { w ->
                        WallpaperThumb(
                            path = w.filePath,
                            framing = if (canAdjust) framings[File(w.filePath).name] else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(aspectRatio)
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onClickLabel = "Opciones",
                                    onLongClickLabel = "Ver en grande",
                                    onLongClick = { viewingId = w.id },
                                    onClick = { selected = w },
                                ),
                        )
                    }
                }
            }
        }
    }

    selected?.let { w ->
        ModalBottomSheet(
            onDismissRequest = { selected = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = isTablet()),
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WallpaperThumb(
                    path = w.filePath,
                    framing = if (canAdjust) framings[File(w.filePath).name] else null,
                    modifier = Modifier
                        .height(260.dp)
                        .aspectRatio(aspectRatio)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClickLabel = "Ver en grande") { viewingId = w.id; selected = null },
                )
                Text(
                    "Toca la foto para verla en grande",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (canAdjust) {
                    OutlinedButton(onClick = { adjustingId = w.id; selected = null }) { Text("Ajustar cómo se ve") }
                }
                Text(
                    "Poner como fondo",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Button(
                    onClick = { vm.setWallpaper(w, WallpaperSetter.BOTH); selected = null },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Ambas pantallas") }
                FilledTonalButton(
                    onClick = { vm.setWallpaper(w, WallpaperSetter.HOME); selected = null },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Home, null)
                    Text("Pantalla de inicio", Modifier.padding(start = 8.dp))
                }
                FilledTonalButton(
                    onClick = { vm.setWallpaper(w, WallpaperSetter.LOCK); selected = null },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Lock, null)
                    Text("Pantalla de bloqueo", Modifier.padding(start = 8.dp))
                }
                TextButton(onClick = { vm.removeWallpaper(w); selected = null }) {
                    Text("Quitar de este tema", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    viewingId?.let { id ->
        if (wallpapers.any { it.id == id }) {
            WallpaperViewer(
                wallpapers = wallpapers,
                startId = id,
                snackbar = snackbar,
                onPageChange = { viewingId = it },
                onSet = { w, flags -> vm.setWallpaper(w, flags) },
                onAdjust = if (canAdjust) { w -> adjustingId = w.id } else null,
                onClose = { viewingId = null },
            )
        }
    }

    wallpapers.firstOrNull { it.id == adjustingId }?.let { w ->
        FramingEditor(
            path = w.filePath,
            initial = remember(w.id) { framings[File(w.filePath).name] ?: Framing() },
            onSave = { framing, setNow -> vm.saveFraming(w, framing, setNow); adjustingId = null },
            onClose = { adjustingId = null },
        )
    }

    if (renaming) {
        NameDialog(
            title = "Renombrar tema",
            initial = theme.name,
            confirmLabel = "Guardar",
            onDismiss = { renaming = false },
            onConfirm = { vm.renameTheme(theme.id, it); renaming = false },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Eliminar «${theme.name}»?") },
            text = { Text("Se borrarán sus ${wallpapers.size} fondos de la app. Las fotos originales de tu galería no se tocan.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.deleteTheme(theme.id) }) {
                    Text("Eliminar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
}
