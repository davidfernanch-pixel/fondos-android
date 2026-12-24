package com.fondos.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fondos.app.data.AppDatabase
import com.fondos.app.data.Framing
import com.fondos.app.data.FramingStore
import com.fondos.app.data.MoodSettings
import com.fondos.app.data.MoodStore
import com.fondos.app.data.RotationSettings
import com.fondos.app.data.SettingsStore
import com.fondos.app.data.ThemeEntity
import com.fondos.app.data.ThemeWithCount
import com.fondos.app.data.WallpaperEntity
import com.fondos.app.wallpaper.ImageStore
import com.fondos.app.wallpaper.LiveWallpaperStatus
import com.fondos.app.wallpaper.LiveWallpaperStore
import com.fondos.app.wallpaper.MoodManager
import com.fondos.app.wallpaper.MoodScheduler
import com.fondos.app.wallpaper.RotationScheduler
import com.fondos.app.wallpaper.WallpaperRotator
import com.fondos.app.wallpaper.WallpaperSetter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(private val app: Application) : AndroidViewModel(app) {

    private val dao = AppDatabase.get(app).dao()

    /** null mientras se carga por primera vez. */
    val themes: StateFlow<List<ThemeWithCount>?> =
        dao.observeThemes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _settings = MutableStateFlow(SettingsStore.load(app))
    val settings: StateFlow<RotationSettings> = _settings.asStateFlow()

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    private val _moodSettings = MutableStateFlow(MoodStore.load(app))
    val moodSettings: StateFlow<MoodSettings> = _moodSettings.asStateFlow()

    /** Id del tema elegido hoy como mood, o null. */
    private val _todayMood = MutableStateFlow(MoodStore.todayMood(app))
    val todayMood: StateFlow<Long?> = _todayMood.asStateFlow()

    /** Próximo cambio de fondo y próximo aviso (epoch, ms); 0 si no hay. */
    private val _nextRotationAt = MutableStateFlow(SettingsStore.nextRotationAt(app))
    val nextRotationAt: StateFlow<Long> = _nextRotationAt.asStateFlow()
    private val _nextReminderAt = MutableStateFlow(MoodStore.nextReminderAt(app))
    val nextReminderAt: StateFlow<Long> = _nextReminderAt.asStateFlow()

    private val _canNotify = MutableStateFlow(MoodManager.canNotify(app))
    val canNotify: StateFlow<Boolean> = _canNotify.asStateFlow()

    private val _liveStatus = MutableStateFlow(LiveWallpaperStore.status(app))
    val liveStatus: StateFlow<LiveWallpaperStatus> = _liveStatus.asStateFlow()

    private val _showMoodPicker = MutableStateFlow(false)
    val showMoodPicker: StateFlow<Boolean> = _showMoodPicker.asStateFlow()

    init {
        // Puede elegirse un mood en la notificación, o saltar una alarma, con la app abierta.
        viewModelScope.launch { MoodManager.changes.collect { refresh() } }
    }

    /** Vuelve a leer la configuración guardada (puede haber cambiado fuera de la app). */
    fun refresh() {
        _settings.value = SettingsStore.load(app)
        _moodSettings.value = MoodStore.load(app)
        _todayMood.value = MoodStore.todayMood(app)
        _nextRotationAt.value = SettingsStore.nextRotationAt(app)
        _nextReminderAt.value = MoodStore.nextReminderAt(app)
        _canNotify.value = MoodManager.canNotify(app)
        _liveStatus.value = LiveWallpaperStore.status(app)
    }

    fun wallpapers(themeId: Long): Flow<List<WallpaperEntity>> = dao.observeWallpapers(themeId)

    // ---- Temas ----

    fun createTheme(name: String, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val id = dao.insertTheme(ThemeEntity(name = name.trim()))
            onCreated(id)
        }
    }

    fun renameTheme(id: Long, name: String) {
        viewModelScope.launch { dao.renameTheme(id, name.trim()) }
    }

    fun deleteTheme(id: Long) {
        viewModelScope.launch {
            val files = dao.getWallpapers(id)
            dao.deleteWallpapersOfTheme(id)
            dao.deleteTheme(id)
            withContext(Dispatchers.IO) { files.forEach { ImageStore.delete(it.filePath) } }
            FramingStore.remove(app, files.map { it.filePath })

            // Si el tema se usaba en la rotación, se quita de ella.
            val s = _settings.value
            if (s.homeThemeId == id || s.lockThemeId == id) {
                updateSettings {
                    it.copy(
                        homeThemeId = if (it.homeThemeId == id) SettingsStore.NONE else it.homeThemeId,
                        lockThemeId = if (it.lockThemeId == id) SettingsStore.SAME_AS_HOME else it.lockThemeId,
                    )
                }
            }
        }
    }

    // ---- Fondos ----

    fun importImages(themeId: Long, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _importing.value = true
            val paths = withContext(Dispatchers.IO) { ImageStore.import(app, uris) }
            dao.insertWallpapers(paths.map { WallpaperEntity(themeId = themeId, filePath = it) })
            _importing.value = false
            val failed = uris.size - paths.size
            _messages.tryEmit(
                buildString {
                    append(if (paths.size == 1) "1 fondo añadido" else "${paths.size} fondos añadidos")
                    if (failed > 0) append(" ($failed no se pudieron leer)")
                }
            )
        }
    }

    fun removeWallpaper(wallpaper: WallpaperEntity) {
        viewModelScope.launch {
            dao.deleteWallpaper(wallpaper.id)
            withContext(Dispatchers.IO) { ImageStore.delete(wallpaper.filePath) }
            FramingStore.remove(app, listOf(wallpaper.filePath))
        }
    }

    private val _framings = MutableStateFlow(FramingStore.all(app))

    /** Ajustes guardados de las fotos, por nombre de archivo. */
    val framings: StateFlow<Map<String, Framing>> = _framings.asStateFlow()

    /** Guarda cómo se coloca la foto y, si [setNow], la pone ya en las dos pantallas. */
    fun saveFraming(wallpaper: WallpaperEntity, framing: Framing, setNow: Boolean) {
        FramingStore.set(app, wallpaper.filePath, framing)
        _framings.value = FramingStore.all(app)
        if (setNow) setWallpaper(wallpaper, WallpaperSetter.BOTH) else _messages.tryEmit("Ajuste guardado")
    }

    fun setWallpaper(wallpaper: WallpaperEntity, flags: Int) {
        viewModelScope.launch {
            val where = when (flags) {
                WallpaperSetter.HOME -> "la pantalla de inicio"
                WallpaperSetter.LOCK -> "la pantalla de bloqueo"
                else -> "ambas pantallas"
            }
            runCatching { WallpaperSetter.apply(app, wallpaper.filePath, flags) }
                .onSuccess {
                    _liveStatus.value = LiveWallpaperStore.status(app)
                    _messages.tryEmit("Fondo puesto en $where")
                }
                .onFailure { _messages.tryEmit("No se pudo poner el fondo") }
        }
    }

    // ---- Rotación ----

    fun updateSettings(transform: (RotationSettings) -> RotationSettings) {
        val old = _settings.value
        val s = transform(old)
        SettingsStore.save(app, s)
        // Solo se vuelve a contar desde cero si cambia el intervalo o se activa/desactiva.
        if (s.enabled != old.enabled || s.intervalMinutes != old.intervalMinutes) {
            RotationScheduler.restart(app, s)
        } else {
            RotationScheduler.ensure(app)
        }
        refresh()
    }

    fun useThemeForRotation(themeId: Long, themeName: String) {
        updateSettings {
            it.copy(enabled = true, homeThemeId = themeId, lockThemeId = SettingsStore.SAME_AS_HOME)
        }
        _messages.tryEmit("Rotación activada con «$themeName»")
    }

    fun rotateNow() {
        viewModelScope.launch {
            val changed = runCatching { WallpaperRotator.rotate(app) }.getOrDefault(false)
            _liveStatus.value = LiveWallpaperStore.status(app)
            _messages.tryEmit(
                if (changed) "Fondo cambiado" else "Elige en la rotación un tema que tenga fondos"
            )
        }
    }

    /** Prepara las imágenes del fondo animado antes de abrir el selector del sistema. */
    suspend fun prepareLiveWallpaper(): Boolean {
        val ok = runCatching { WallpaperRotator.prepareLiveWallpaper(app) }.getOrDefault(false)
        if (!ok) _messages.tryEmit("Añade primero algún fondo")
        return ok
    }

    // ---- Mood del día ----

    fun updateMoodSettings(transform: (MoodSettings) -> MoodSettings) {
        val s = transform(_moodSettings.value)
        MoodStore.save(app, s)
        MoodScheduler.restart(app, s)
        refresh()
    }

    fun showMessage(text: String) {
        _messages.tryEmit(text)
    }

    fun openMoodPicker() {
        _showMoodPicker.value = true
    }

    fun closeMoodPicker() {
        _showMoodPicker.value = false
    }

    fun chooseMood(themeId: Long, themeName: String) {
        _showMoodPicker.value = false
        viewModelScope.launch {
            val changed = MoodManager.applyMood(app, themeId)
            refresh()
            _messages.tryEmit(
                if (changed) "Mood de hoy: $themeName" else "Mood de hoy: $themeName (no se pudo cambiar el fondo)"
            )
        }
    }
}
