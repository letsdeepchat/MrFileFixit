package com.mrfilefixit.core.domain.file

import com.mrfilefixit.core.domain.prefs.UserPreferencesRepository
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.domain.result.failure
import com.mrfilefixit.core.domain.result.success
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DeliveryCountingFileRepositoryTest {
    private val files = mockk<FileRepository>()
    private val preferences = mockk<UserPreferencesRepository>(relaxed = true)
    private val repository = DeliveryCountingFileRepository(files, preferences)
    private val destination = DestinationUri("content://picked")

    @Test
    fun `saving or sharing the files of one job counts once`() = runTest {
        coEvery { files.saveTo(any(), any()) } returns success(Unit)
        coEvery { files.shareUri(any()) } returns success("content://shared")

        repository.saveTo(output("/cache/jobs/a/1.jpg"), destination)
        repository.saveTo(output("/cache/jobs/a/2.jpg"), destination)
        repository.shareUri(output("/cache/jobs/a/1.jpg"))
        coVerify(exactly = 1) { preferences.countDelivery() }

        repository.shareUri(output("/cache/jobs/b/1.jpg"))
        coVerify(exactly = 2) { preferences.countDelivery() }
    }

    @Test
    fun `a failed save is passed on and not counted`() = runTest {
        val failed = failure(AppError.PermissionDenied)
        coEvery { files.saveTo(any(), any()) } returns failed

        assertEquals(failed, repository.saveTo(output("/cache/jobs/a/1.jpg"), destination))
        coVerify(exactly = 0) { preferences.countDelivery() }
    }

    private fun output(path: String) =
        OutputFile(path = path, displayName = "x.jpg", mimeType = "image/jpeg", sizeBytes = 1)
}
