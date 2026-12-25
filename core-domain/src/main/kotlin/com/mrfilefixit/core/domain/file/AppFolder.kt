package com.mrfilefixit.core.domain.file

import com.mrfilefixit.core.domain.result.AppResult
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Every file saved with Save goes into a folder of this name (Download/Mr File Fixit on Android 10+). */
const val APP_SAVE_FOLDER_NAME = "Mr File Fixit"

/** Where a saved file ended up: its URI and the folder as people see it, e.g. "Download/Mr File Fixit". */
data class SavedLocation(val uri: String, val displayName: String, val folderLabel: String, val mimeType: String) {
    override fun toString(): String = "SavedLocation(mime=$mimeType)"
}

/** Saves job outputs straight into the app's own public folder, creating it when needed. */
interface AppFolderStore {
    /** False where Android needs a storage permission for this (before Android 10): "Save as" is used there. */
    val isAvailable: Boolean

    /** Copies [output] into the folder as [displayName], made unique ("name (1).pdf") if that name is taken. */
    suspend fun save(output: OutputFile, displayName: String): AppResult<SavedLocation>

    /** True while the saved file at [uri] still exists. */
    suspend fun exists(uri: String): Boolean
}

/**
 * The "save into the app folder" destination. Screens pass it to their existing save action instead of a URI from
 * "Save as"; the file repository recognises it and saves into [APP_SAVE_FOLDER_NAME]. It carries the file name the
 * screen would have suggested, so names stay the same as before.
 */
object AppFolder {
    private const val PREFIX = "mff-app-folder:"

    fun destination(displayName: String): DestinationUri =
        DestinationUri(PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(displayName.toByteArray()))

    /** The suggested name when [destination] is the app folder, else null. */
    fun nameOf(destination: DestinationUri): String? = destination.value
        .takeIf { it.startsWith(PREFIX) }
        ?.let { encoded ->
            runCatching {
                String(
                    Base64.getUrlDecoder().decode(encoded.removePrefix(PREFIX)),
                )
            }.getOrNull()
        }

    /**
     * [name] when [taken] says it is free, else "base (1).ext", "base (2).ext"... The first free one wins; after
     * [MAX_TRIES] a timestamp makes it unique.
     */
    fun uniqueName(name: String, taken: (String) -> Boolean, now: () -> Long = System::currentTimeMillis): String {
        if (!taken(name)) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val base = name.substring(0, dot)
        val extension = name.substring(dot)
        for (n in 1..MAX_TRIES) {
            val candidate = "$base ($n)$extension"
            if (!taken(candidate)) return candidate
        }
        return "$base ${now()}$extension"
    }

    private const val MAX_TRIES = 99
}

/** Tells the app shell that a file was saved, so it can confirm where ("Saved to Mr File Fixit") with Open / Share. */
@Singleton
class SaveNotifier @Inject constructor() {
    private val flow = MutableSharedFlow<SavedLocation>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val saved: SharedFlow<SavedLocation> = flow.asSharedFlow()

    fun notify(location: SavedLocation) {
        flow.tryEmit(location)
    }
}
