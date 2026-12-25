package com.mrfilefixit.app.recent

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import com.mrfilefixit.core.domain.file.DestinationUri
import com.mrfilefixit.core.domain.file.SavedLocation
import com.mrfilefixit.core.domain.recent.RecentEntry
import com.mrfilefixit.core.domain.recent.RecentFeature
import com.mrfilefixit.core.domain.recent.RecentFile
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.domain.result.AppResult
import com.mrfilefixit.core.domain.result.failure
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * What the app shell, Home, More and the Recent Changes screens need from the data layer: the recent files, the
 * "saved" confirmations, and which tool is open (so saves and shares are tagged with it). Provided by the activity's
 * view model through [LocalRecentServices]; previews and UI tests get the empty [NoRecentServices].
 */
@Stable
interface RecentServices {
    val recent: StateFlow<List<RecentEntry>>

    /** One event per file saved into the app folder, for the "Saved to Mr File Fixit" message. */
    val saved: Flow<SavedLocation>

    /** The user is now in [feature] (null: not in a tool). */
    fun onFeatureShown(feature: RecentFeature?)

    suspend fun open(id: String): AppResult<RecentFile>

    suspend fun saveCopy(id: String, destination: DestinationUri): AppResult<SavedLocation>

    fun remove(id: String)

    fun clear()
}

object NoRecentServices : RecentServices {
    override val recent: StateFlow<List<RecentEntry>> = MutableStateFlow(emptyList())
    override val saved: Flow<SavedLocation> = emptyFlow()

    override fun onFeatureShown(feature: RecentFeature?) = Unit

    override suspend fun open(id: String): AppResult<RecentFile> = failure(AppError.FileNotFound)

    override suspend fun saveCopy(id: String, destination: DestinationUri): AppResult<SavedLocation> =
        failure(AppError.FileNotFound)

    override fun remove(id: String) = Unit

    override fun clear() = Unit
}

val LocalRecentServices = staticCompositionLocalOf<RecentServices> { NoRecentServices }
