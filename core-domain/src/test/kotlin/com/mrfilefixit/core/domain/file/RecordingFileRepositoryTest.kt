package com.mrfilefixit.core.domain.file

import com.mrfilefixit.core.domain.recent.RecentAction
import com.mrfilefixit.core.domain.recent.RecentFeature
import com.mrfilefixit.core.domain.recent.RecentFeatureTracker
import com.mrfilefixit.core.domain.recent.RecentRepository
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.domain.result.failure
import com.mrfilefixit.core.domain.result.success
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RecordingFileRepositoryTest {
    private val files = mockk<FileRepository>()
    private val folder = mockk<AppFolderStore>()
    private val recent = mockk<RecentRepository>(relaxed = true)
    private val tracker = RecentFeatureTracker().apply { feature = RecentFeature.SCAN }
    private val notifier = SaveNotifier()
    private val repository = RecordingFileRepository(files, folder, recent, tracker, notifier)
    private val output = OutputFile("/cache/jobs/a/Scan.pdf", "Scan.pdf", "application/pdf", 10)
    private val location = SavedLocation("content://media/1", "Scan (1).pdf", "Download/Mr File Fixit", output.mimeType)

    @Test
    fun `save goes into the app folder under the suggested name and is recorded with its place`() = runTest {
        coEvery { folder.save(output, "Scan.pdf") } returns success(location)

        assertEquals(success(Unit), repository.saveTo(output, AppFolder.destination("Scan.pdf")))
        coVerify { recent.record(output, RecentFeature.SCAN, RecentAction.SAVED, location) }
        coVerify(exactly = 0) { files.saveTo(any(), any()) }
    }

    @Test
    fun `save as still writes to the picked document`() = runTest {
        val picked = DestinationUri("content://picked")
        coEvery { files.saveTo(output, picked) } returns success(Unit)

        assertEquals(success(Unit), repository.saveTo(output, picked))
        coVerify { recent.record(output, RecentFeature.SCAN, RecentAction.SAVED, match { it.uri == picked.value }) }
    }

    @Test
    fun `a failed save is passed on and not recorded`() = runTest {
        coEvery { folder.save(any(), any()) } returns failure(AppError.StorageFull)

        assertEquals(failure(AppError.StorageFull), repository.saveTo(output, AppFolder.destination("Scan.pdf")))
        coVerify(exactly = 0) { recent.record(any(), any(), any(), any()) }
    }

    @Test
    fun `share is recorded without a place`() = runTest {
        coEvery { files.shareUri(output) } returns success("content://shared")

        repository.shareUri(output)
        coVerify { recent.record(output, RecentFeature.SCAN, RecentAction.SHARED, null) }
    }
}
