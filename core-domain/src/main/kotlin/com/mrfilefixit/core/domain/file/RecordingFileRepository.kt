package com.mrfilefixit.core.domain.file

import com.mrfilefixit.core.domain.recent.RecentAction
import com.mrfilefixit.core.domain.recent.RecentFeature
import com.mrfilefixit.core.domain.recent.RecentFeatureTracker
import com.mrfilefixit.core.domain.recent.RecentRepository
import com.mrfilefixit.core.domain.result.AppResult
import com.mrfilefixit.core.domain.result.Result
import com.mrfilefixit.core.domain.result.map

/**
 * The one place every Save and Share passes through, so no tool needs to know about the app folder or Recent Changes:
 *
 *  - A save to [AppFolder.destination] goes into the "Mr File Fixit" folder ([AppFolderStore]); any other destination
 *    is a "Save as" document and is written as before.
 *  - A successful save tells the shell where the file went ([SaveNotifier]) and is added to Recent Changes with that
 *    place; a successful share is added too. Recording never changes the result the tool sees.
 */
class RecordingFileRepository(
    private val files: FileRepository,
    private val folder: AppFolderStore,
    private val recent: RecentRepository,
    private val tracker: RecentFeatureTracker,
    private val notifier: SaveNotifier,
) : FileRepository by files {

    override suspend fun saveTo(output: OutputFile, destination: DestinationUri): AppResult<Unit> {
        val name = AppFolder.nameOf(destination)
        if (name == null) {
            val result = files.saveTo(output, destination)
            if (result is Result.Success) {
                // "Save as": the user picked the folder, which the app cannot name, so the label stays empty.
                record(
                    output,
                    RecentAction.SAVED,
                    SavedLocation(destination.value, output.displayName, "", output.mimeType),
                )
            }
            return result
        }
        val saved = folder.save(output, name.ifBlank { output.displayName })
        if (saved is Result.Success) {
            notifier.notify(saved.value)
            record(output, RecentAction.SAVED, saved.value)
        }
        return saved.map { }
    }

    override suspend fun shareUri(output: OutputFile): AppResult<String> =
        files.shareUri(output).also { if (it is Result.Success) record(output, RecentAction.SHARED, null) }

    private suspend fun record(output: OutputFile, action: RecentAction, location: SavedLocation?) {
        recent.record(output, tracker.feature ?: featureOf(output), action, location)
    }

    /** Only used when the shell has not said which tool is open: a reasonable guess from the file type. */
    private fun featureOf(output: OutputFile): RecentFeature =
        if (output.mimeType.startsWith("image/")) RecentFeature.IMAGE else RecentFeature.PDF
}
