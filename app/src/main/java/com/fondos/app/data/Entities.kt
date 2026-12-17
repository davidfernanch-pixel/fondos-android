package com.fondos.app.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Un tema es una colección de fondos (p. ej. "Montaña", "Minimalista"). */
@Entity(tableName = "themes")
data class ThemeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Un fondo guardado dentro de la app; [filePath] apunta a la copia interna de la imagen. */
@Entity(
    tableName = "wallpapers",
    foreignKeys = [
        ForeignKey(
            entity = ThemeEntity::class,
            parentColumns = ["id"],
            childColumns = ["themeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("themeId")],
)
data class WallpaperEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val themeId: Long,
    val filePath: String,
    val addedAt: Long = System.currentTimeMillis(),
)

/** Tema con el número de fondos y una imagen de portada para la pantalla principal. */
data class ThemeWithCount(
    @Embedded val theme: ThemeEntity,
    val wallpaperCount: Int,
    val coverPath: String?,
)
