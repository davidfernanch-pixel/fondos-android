package com.fondos.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

private const val THEMES_QUERY = """
    SELECT t.*,
        (SELECT COUNT(*) FROM wallpapers w WHERE w.themeId = t.id) AS wallpaperCount,
        (SELECT w.filePath FROM wallpapers w WHERE w.themeId = t.id
            ORDER BY w.addedAt DESC LIMIT 1) AS coverPath
    FROM themes t
    ORDER BY t.createdAt
    """

@Dao
interface FondosDao {

    @Query(THEMES_QUERY)
    fun observeThemes(): Flow<List<ThemeWithCount>>

    @Query(THEMES_QUERY)
    suspend fun getThemes(): List<ThemeWithCount>

    @Insert
    suspend fun insertTheme(theme: ThemeEntity): Long

    @Query("UPDATE themes SET name = :name WHERE id = :id")
    suspend fun renameTheme(id: Long, name: String)

    @Query("DELETE FROM themes WHERE id = :id")
    suspend fun deleteTheme(id: Long)

    @Query("SELECT * FROM wallpapers WHERE themeId = :themeId ORDER BY addedAt, id")
    fun observeWallpapers(themeId: Long): Flow<List<WallpaperEntity>>

    @Query("SELECT * FROM wallpapers WHERE themeId = :themeId ORDER BY addedAt, id")
    suspend fun getWallpapers(themeId: Long): List<WallpaperEntity>

    @Insert
    suspend fun insertWallpapers(wallpapers: List<WallpaperEntity>)

    @Query("DELETE FROM wallpapers WHERE id = :id")
    suspend fun deleteWallpaper(id: Long)

    @Query("DELETE FROM wallpapers WHERE themeId = :themeId")
    suspend fun deleteWallpapersOfTheme(themeId: Long)
}
