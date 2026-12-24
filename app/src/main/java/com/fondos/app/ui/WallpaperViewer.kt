package com.fondos.app.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.fondos.app.data.WallpaperEntity
import com.fondos.app.wallpaper.WallpaperSetter
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f

/**
 * Fondos del tema a pantalla completa: deslizar para pasar de uno a otro, pellizcar o tocar dos
 * veces para ampliar, y un toque para esconder los botones.
 */
@Composable
fun WallpaperViewer(
    wallpapers: List<WallpaperEntity>,
    startId: Long,
    snackbar: SnackbarHostState,
    onPageChange: (Long) -> Unit,
    onSet: (WallpaperEntity, Int) -> Unit,
    /** null si aquí no se puede ajustar (tablets y fondo animado). */
    onAdjust: ((WallpaperEntity) -> Unit)?,
    onClose: () -> Unit,
) {
    val pager = rememberPagerState(
        initialPage = wallpapers.indexOfFirst { it.id == startId }.coerceAtLeast(0),
    ) { wallpapers.size }
    var controls by remember { mutableStateOf(true) }

    BackHandler(onBack = onClose)
    HideSystemBars()
    LaunchedEffect(pager.settledPage, wallpapers) {
        wallpapers.getOrNull(pager.settledPage)?.let { onPageChange(it.id) }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager,
            key = { wallpapers[it].id },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            ZoomableImage(
                path = wallpapers[page].filePath,
                description = "Fondo ${page + 1} de ${wallpapers.size}",
                active = pager.settledPage == page,
                onTap = { controls = !controls },
            )
        }

        AnimatedVisibility(controls, Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.align(Alignment.TopStart).background(Color.Black.copy(alpha = .5f), CircleShape),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Cerrar", tint = Color.White)
                }
                Text(
                    "${pager.currentPage + 1} / ${wallpapers.size}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .background(Color.Black.copy(alpha = .5f), CircleShape)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
                Column(
                    Modifier.align(Alignment.BottomCenter).widthIn(max = 480.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val set = { flags: Int ->
                        wallpapers.getOrNull(pager.currentPage)?.let { onSet(it, flags) }
                        Unit
                    }
                    if (onAdjust != null) {
                        FilledTonalButton(
                            onClick = { wallpapers.getOrNull(pager.currentPage)?.let(onAdjust) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Ajustar cómo se ve") }
                    }
                    Button(onClick = { set(WallpaperSetter.BOTH) }, Modifier.fillMaxWidth()) {
                        Text("Poner en ambas pantallas")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { set(WallpaperSetter.HOME) }, Modifier.weight(1f)) { Text("Inicio") }
                        FilledTonalButton(onClick = { set(WallpaperSetter.LOCK) }, Modifier.weight(1f)) { Text("Bloqueo") }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 64.dp))
    }
}

@Composable
private fun ZoomableImage(path: String, description: String, active: Boolean, onTap: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var box by remember { mutableStateOf(Size.Zero) }
    var image by remember { mutableStateOf(Size.Zero) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    // La foto no puede salirse de la pantalla: solo se mueve lo que sobresale.
    fun clamp(o: Offset, s: Float): Offset {
        if (image.width <= 0f || box.width <= 0f) return Offset.Zero
        val fit = minOf(box.width / image.width, box.height / image.height)
        val maxX = ((image.width * fit * s - box.width) / 2).coerceAtLeast(0f)
        val maxY = ((image.height * fit * s - box.height) / 2).coerceAtLeast(0f)
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    // Amplía manteniendo quieto el punto [center] (en coordenadas de la pantalla).
    fun zoomTo(target: Float, center: Offset, from: Float = scale, start: Offset = offset): Offset {
        val c = center - Offset(box.width / 2, box.height / 2)
        return clamp(c - (c - start) * (target / from), target)
    }

    // Al pasar a otra foto, esta vuelve a su tamaño.
    LaunchedEffect(active) {
        if (!active) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged {
                box = it.toSize()
                offset = clamp(offset, scale)
            }
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { at ->
                        val from = scale
                        val start = offset
                        val target = if (from > 1.05f) 1f else DOUBLE_TAP_ZOOM
                        val end = zoomTo(target, at, from, start)
                        scope.launch {
                            Animatable(0f).animateTo(1f) {
                                scale = from + (target - from) * value
                                offset = start + (end - start) * value
                            }
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                // Con un dedo y sin ampliar no se consume nada, para que se pueda pasar de foto.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var moving = false
                    var pan = Offset.Zero
                    var zoom = 1f
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers > 1 || scale > 1f) {
                            val panNow = event.calculatePan()
                            val zoomNow = event.calculateZoom()
                            if (!moving) {
                                pan += panNow
                                zoom *= zoomNow
                                val spread = abs(1 - zoom) * event.calculateSpread()
                                moving = pan.getDistance() > viewConfiguration.touchSlop / 2 ||
                                    spread > viewConfiguration.touchSlop / 2
                            }
                            if (moving) {
                                val target = (scale * zoomNow).coerceIn(1f, MAX_ZOOM)
                                val center = event.calculateCentroid(useCurrent = false)
                                if (center != Offset.Unspecified) {
                                    offset = clamp(zoomTo(target, center) + panNow, target)
                                    scale = target
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        AsyncImage(
            // Más resolución que la pantalla, para que al ampliar se vea nítida.
            model = remember(path) { ImageRequest.Builder(context).data(File(path)).size(2560, 5712).build() },
            contentDescription = null,
            contentScale = ContentScale.Fit,
            onSuccess = { image = Size(it.result.image.width.toFloat(), it.result.image.height.toFloat()) },
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
        )
    }
}

private fun androidx.compose.ui.input.pointer.PointerEvent.calculateSpread(): Float {
    val down = changes.filter { it.pressed }
    if (down.size < 2) return 0f
    return (down[0].position - down[1].position).getDistance() / 2
}

/** Esconde las barras del sistema mientras se mira la foto; se asoman deslizando desde el borde. */
@Composable
internal fun HideSystemBars() {
    val activity: Activity? = LocalActivity.current
    DisposableEffect(activity) {
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}
