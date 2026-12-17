package com.fondos.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.fondos.app.MainViewModel
import java.io.File

/** Hoja para elegir el mood de hoy: cada tema con fondos es un mood. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoodPickerSheet(vm: MainViewModel) {
    val themes by vm.themes.collectAsStateWithLifecycle()
    val todayMood by vm.todayMood.collectAsStateWithLifecycle()
    val moods = themes.orEmpty().filter { it.wallpaperCount > 0 }

    ModalBottomSheet(onDismissRequest = vm::closeMoodPicker) {
        Text(
            "¿Qué mood tienes hoy?",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Text(
            "Elige un tema y cambiaré tu fondo",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        )
        if (moods.isEmpty()) {
            EmptyState(
                "No hay moods todavía",
                "Añade fondos a algún tema para poder elegirlo como mood.",
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                items(moods, key = { it.theme.id }) { item ->
                    val selected = item.theme.id == todayMood
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { vm.chooseMood(item.theme.id, item.theme.name) }
                            .background(
                                if (selected) MaterialTheme.colorScheme.secondaryContainer
                                else Color.Transparent
                            )
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        val thumb = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))
                        if (item.coverPath != null) {
                            AsyncImage(
                                model = File(item.coverPath),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = thumb,
                            )
                        } else {
                            Box(thumb.background(MaterialTheme.colorScheme.surfaceVariant))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.theme.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                if (item.wallpaperCount == 1) "1 fondo" else "${item.wallpaperCount} fondos",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (selected) {
                            Text(
                                "Hoy",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}
