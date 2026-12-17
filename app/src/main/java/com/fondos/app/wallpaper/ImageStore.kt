package com.fondos.app.wallpaper

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.UUID

/** Copia las imágenes elegidas a la carpeta privada de la app, para que no dependan de la galería. */
object ImageStore {

    private fun dir(context: Context) = File(context.filesDir, "wallpapers").apply { mkdirs() }

    /** Devuelve las rutas de las copias que se pudieron hacer. */
    fun import(context: Context, uris: List<Uri>): List<String> = uris.mapNotNull { uri ->
        runCatching {
            val file = File(dir(context), UUID.randomUUID().toString())
            context.contentResolver.openInputStream(uri)!!.use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            file.absolutePath
        }.getOrNull()
    }

    fun delete(path: String) {
        File(path).delete()
    }
}
