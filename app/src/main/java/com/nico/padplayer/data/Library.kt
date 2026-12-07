package com.nico.padplayer.data

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Procura no MediaStore do Android os MP3 do celular e os áudios baixados pelo app. */
object Library {
    /** Onde ficam os áudios baixados. Só daqui entram os M4A, para não trazer gravações de voz. */
    const val DOWNLOAD_FOLDER = "Music/PlayerAll"

    private val folderColumn = if (Build.VERSION.SDK_INT >= 29) "relative_path" else "_data"
    private const val IN_DOWNLOADS = "LIKE '%$DOWNLOAD_FOLDER/%'"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    val tracks: StateFlow<List<Track>> = _tracks.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    /** true depois da primeira busca, mesmo que não ache nada. */
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    fun refresh(context: Context) {
        val app = context.applicationContext
        scope.launch {
            _loading.value = true
            _tracks.value = try {
                query(app)
            } catch (e: Exception) {
                emptyList()
            }
            _loading.value = false
            _loaded.value = true
        }
    }

    private suspend fun query(context: Context): List<Track> = query(
        context,
        "mime_type IN (?, ?) OR _display_name LIKE ? OR (_display_name LIKE ? AND $folderColumn $IN_DOWNLOADS)",
        arrayOf("audio/mpeg", "audio/mp3", "%.mp3", "%.m4a"),
    )

    /** Áudio baixado pelo app, pelo nome do arquivo com extensão. */
    suspend fun findDownloaded(context: Context, fileName: String): Track? = query(
        context, "_display_name = ? AND $folderColumn $IN_DOWNLOADS", arrayOf(fileName)
    ).firstOrNull()

    private suspend fun query(
        context: Context,
        selection: String,
        args: Array<String>,
    ): List<Track> = withContext(Dispatchers.IO) {
        val collection = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf("_id", "_display_name", "duration", folderColumn)
        val sort = "_display_name COLLATE NOCASE ASC"

        val result = ArrayList<Track>()
        context.contentResolver.query(collection, projection, selection, args, sort)?.use { c ->
            val idCol = c.getColumnIndexOrThrow("_id")
            val nameCol = c.getColumnIndexOrThrow("_display_name")
            val durCol = c.getColumnIndexOrThrow("duration")
            val folderCol = c.getColumnIndexOrThrow(folderColumn)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val display = c.getString(nameCol) ?: continue
                val rawFolder = c.getString(folderCol) ?: ""
                val folder = if (Build.VERSION.SDK_INT >= 29) {
                    rawFolder.trim('/')
                } else {
                    File(rawFolder).parentFile?.name ?: ""
                }
                result += Track(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id).toString(),
                    name = display.substringBeforeLast('.', display),
                    folder = folder,
                    durationMs = c.getLong(durCol),
                )
            }
        }
        result
    }
}
