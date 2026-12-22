package com.mrfilefixit.core.domain.file

import com.mrfilefixit.core.domain.prefs.UserPreferencesRepository
import com.mrfilefixit.core.domain.result.AppResult
import com.mrfilefixit.core.domain.result.Result
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/**
 * Counts finished pieces of work, so the rating prompt can wait until the app has been useful a few times. A job
 * counts once, however many of its files are saved or shared.
 */
class DeliveryCountingFileRepository(
    private val files: FileRepository,
    private val preferences: UserPreferencesRepository,
) : FileRepository by files {
    private val lastCountedJob = AtomicReference<String?>(null)

    override suspend fun saveTo(output: OutputFile, destination: DestinationUri): AppResult<Unit> =
        files.saveTo(output, destination).also { count(output, it) }

    override suspend fun shareUri(output: OutputFile): AppResult<String> =
        files.shareUri(output).also { count(output, it) }

    private suspend fun count(output: OutputFile, result: AppResult<*>) {
        if (result !is Result.Success) return
        val job = File(output.path).parent
        if (lastCountedJob.getAndSet(job) != job) preferences.countDelivery()
    }
}
