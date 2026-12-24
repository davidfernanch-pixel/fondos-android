package com.fondos.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import com.fondos.app.data.Framing
import com.fondos.app.wallpaper.FramingRenderer
import com.fondos.app.wallpaper.WallpaperSetter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val THUMB_WIDTH = 480

/** Miniatura de un fondo tal y como quedará en la pantalla, con su ajuste si lo tiene. */
@Composable
fun WallpaperThumb(path: String, framing: Framing?, modifier: Modifier = Modifier) {
    if (framing == null) {
        AsyncImage(File(path), contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
        return
    }
    val context = LocalContext.current
    val screen = remember { WallpaperSetter.screenSize(context) }
    val image by produceState<ImageBitmap?>(null, path, framing) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                FramingRenderer.render(path, THUMB_WIDTH, THUMB_WIDTH * screen.second / screen.first, framing).asImageBitmap()
            }.getOrNull()
        }
    }
    Box(modifier) {
        image?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
    }
}
