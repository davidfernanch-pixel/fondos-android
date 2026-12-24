package com.fondos.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.fondos.app.data.Backdrop
import com.fondos.app.data.Framing
import com.fondos.app.data.alignmentFor
import com.fondos.app.data.place
import com.fondos.app.wallpaper.FramingRenderer
import com.fondos.app.wallpaper.WallpaperSetter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Para no perder lo que se está ajustando al girar el móvil. */
private val FramingSaver = Saver<Framing, String>(save = { it.encode() }, restore = { Framing.decode(it) })

private class LoadedPhoto(val size: Size, val renderer: FramingRenderer)

/** Elegir cómo encaja una foto en la pantalla: arrastrar, pellizcar o usar los botones. */
@Composable
fun FramingEditor(
    path: String,
    initial: Framing,
    onSave: (framing: Framing, setNow: Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val screen = remember { WallpaperSetter.screenSize(context) }
    var failed by remember { mutableStateOf(false) }
    val photo by produceState<LoadedPhoto?>(null, path) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val bitmap = FramingRenderer.decode(path, screen.first, screen.second, zoom = 1.5f)
                LoadedPhoto(Size(bitmap.width.toFloat(), bitmap.height.toFloat()), FramingRenderer(bitmap, screen.first, screen.second))
            }.getOrNull()
        }
        failed = value == null
    }
    var framing by rememberSaveable(path, stateSaver = FramingSaver) { mutableStateOf(initial) }
    var controls by remember { mutableStateOf(true) }
    var box by remember { mutableStateOf(Size.Zero) }

    BackHandler(onBack = onClose)
    HideSystemBars()

    val loaded = photo
    val whole = loaded?.let {
        Framing.wholeZoom(it.size.width, it.size.height, screen.first.toFloat(), screen.second.toFloat())
    } ?: 1f

    /** Cambia el zoom dejando quieto el punto [at] de la pantalla y moviendo después [pan]. */
    fun transform(zoomBy: Float, at: Offset, pan: Offset) {
        val size = loaded?.size ?: return
        if (box.width <= 0f) return
        val old = framing.place(size.width, size.height, box.width, box.height)
        val zoom = (framing.zoom * zoomBy).coerceIn(whole, Framing.MAX_ZOOM)
        val new = framing.copy(zoom = zoom).place(size.width, size.height, box.width, box.height)
        val k = new.width / old.width
        val left = at.x - (at.x - old.left) * k + pan.x
        val top = at.y - (at.y - old.top) * k + pan.y
        framing = framing.copy(
            zoom = zoom,
            alignX = alignmentFor(left, new.width, box.width),
            alignY = alignmentFor(top, new.height, box.height),
        )
    }

    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        if (loaded != null) {
            Canvas(
                Modifier
                    // Con el móvil tumbado se sigue enseñando la pantalla en vertical.
                    .aspectRatio(screen.first.toFloat() / screen.second)
                    .clipToBounds()
                    .onSizeChanged { box = it.toSize() }
                    .semantics { contentDescription = "Así quedará el fondo" }
                    .pointerInput(loaded) { detectTapGestures(onTap = { controls = !controls }) }
                    .pointerInput(loaded) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var moving = false
                            var pan = Offset.Zero
                            do {
                                val event = awaitPointerEvent()
                                val panNow = event.calculatePan()
                                pan += panNow
                                val pinching = event.changes.count { it.pressed } > 1
                                moving = moving || pinching || pan.getDistance() > viewConfiguration.touchSlop
                                if (moving) {
                                    val at = event.calculateCentroid(useCurrent = false)
                                    if (at != Offset.Unspecified) transform(event.calculateZoom(), at, panNow)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                            // Muy cerca de llenar o de verse entera, se termina de encajar.
                            val near = listOf(1f, whole).firstOrNull { abs(framing.zoom - it) < .025f }
                            if (moving && near != null) framing = framing.copy(zoom = near)
                        }
                    },
            ) {
                drawIntoCanvas { loaded.renderer.draw(it.nativeCanvas, size.width, size.height, framing) }
            }
        } else if (failed) {
            Text("No se pudo abrir la foto", color = Color.White)
        } else {
            CircularProgressIndicator()
        }

        AnimatedVisibility(controls, Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.align(Alignment.TopStart).background(Color.Black.copy(alpha = .5f), CircleShape),
                ) { Icon(Icons.Default.Close, contentDescription = "Salir sin guardar", tint = Color.White) }

                if (loaded != null) {
                    Controls(
                        framing = framing,
                        whole = whole,
                        photo = loaded.size,
                        screen = Size(screen.first.toFloat(), screen.second.toFloat()),
                        onChange = { framing = it },
                        onSave = { onSave(framing, it) },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }
}

@Composable
private fun Controls(
    framing: Framing,
    whole: Float,
    photo: Size,
    screen: Size,
    onChange: (Framing) -> Unit,
    onSave: (setNow: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val place = framing.place(photo.width, photo.height, screen.width, screen.height)
    val slackX = abs(place.width - screen.width) > 2
    val slackY = abs(place.height - screen.height) > 2
    val gaps = place.width < screen.width - 2 || place.height < screen.height - 2

    Column(
        modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = .65f), RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            "Arrastra para mover y pellizca para acercar. Toca la foto para esconder esto.",
            color = Color.White.copy(alpha = .8f),
            style = MaterialTheme.typography.bodySmall,
        )
        ChipRow("Tamaño") {
            Chip("Llenar", framing.zoom == 1f) { onChange(framing.copy(zoom = 1f, alignX = 0f, alignY = 0f)) }
            if (whole < .99f) {
                Chip("Entera", abs(framing.zoom - whole) < .001f) {
                    onChange(framing.copy(zoom = whole, alignX = 0f, alignY = 0f))
                }
            }
        }
        if (slackX || slackY) {
            ChipRow("Posición") {
                Chip("Centro", framing.alignX == 0f && framing.alignY == 0f) { onChange(framing.copy(alignX = 0f, alignY = 0f)) }
                if (slackY) {
                    Chip("Arriba", framing.alignY == 1f) { onChange(framing.copy(alignY = 1f)) }
                    Chip("Abajo", framing.alignY == -1f) { onChange(framing.copy(alignY = -1f)) }
                }
                if (slackX) {
                    Chip("Izquierda", framing.alignX == 1f) { onChange(framing.copy(alignX = 1f)) }
                    Chip("Derecha", framing.alignX == -1f) { onChange(framing.copy(alignX = -1f)) }
                }
            }
        }
        if (gaps) {
            ChipRow("Huecos") {
                Chip("Difuminado", framing.backdrop == Backdrop.BLUR) { onChange(framing.copy(backdrop = Backdrop.BLUR)) }
                Chip("Su color", framing.backdrop == Backdrop.COLOR) { onChange(framing.copy(backdrop = Backdrop.COLOR)) }
                Chip("Negro", framing.backdrop == Backdrop.BLACK) { onChange(framing.copy(backdrop = Backdrop.BLACK)) }
            }
        }
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { onSave(false) }, Modifier.weight(1f)) { Text("Guardar") }
            Button(onClick = { onSave(true) }, Modifier.weight(1.4f)) { Text("Guardar y poner") }
        }
    }
}

@Composable
private fun ChipRow(label: String, chips: @Composable () -> Unit) {
    Column {
        Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text) },
        colors = FilterChipDefaults.filterChipColors(labelColor = Color.White),
    )
}
