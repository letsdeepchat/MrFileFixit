package com.mrfilefixit.core.domain.recent

import com.mrfilefixit.core.domain.file.DestinationUri
import com.mrfilefixit.core.domain.file.OutputFile
import com.mrfilefixit.core.domain.file.SavedLocation
import com.mrfilefixit.core.domain.result.AppResult
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/** A recent file ready to open or share: a `content://` URI with read access the app can grant. */
data class RecentFile(val entry: RecentEntry, val uri: String) {
    override fun toString(): String = "RecentFile($entry)"
}

/** Recent Changes: newest first, kept on the phone only. */
interface RecentRepository {
    val entries: Flow<List<RecentEntry>>

    /** Adds [output] (keeping a private copy) after it was saved to [location] or shared. Never fails the caller. */
    suspend fun record(output: OutputFile, feature: RecentFeature, action: RecentAction, location: SavedLocation?)

    /**
     * The file behind [id]: the private copy when it is still there, else the user's saved copy when the app can
     * still read it. [com.mrfilefixit.core.domain.result.AppError.FileNotFound] when neither is available.
     */
    suspend fun open(id: String): AppResult<RecentFile>

    /**
     * Saves the file behind [id] again: into the app folder for [com.mrfilefixit.core.domain.file.AppFolder]
     * destinations, else into the "Save as" document. The entry moves to the top with its new place.
     */
    suspend fun saveCopy(id: String, destination: DestinationUri): AppResult<SavedLocation>

    suspend fun remove(id: String)

    /** Removes every entry and every private copy. */
    suspend fun clear()
}

/**
 * Which tool the user is in, set by the app shell as the user moves between tabs and screens. The save and share
 * paths read it to tag Recent Changes entries, so no tool has to know about Recent Changes.
 */
@Singleton
class RecentFeatureTracker @Inject constructor() {
    private val current = AtomicReference<RecentFeature?>(null)

    var feature: RecentFeature?
        get() = current.get()
        set(value) = current.set(value)
}
