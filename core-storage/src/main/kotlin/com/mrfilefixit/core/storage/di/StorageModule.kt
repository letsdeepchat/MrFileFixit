package com.mrfilefixit.core.storage.di

import com.mrfilefixit.core.domain.biodata.BiodataRepository
import com.mrfilefixit.core.domain.file.DeliveryCountingFileRepository
import com.mrfilefixit.core.domain.file.FileRepository
import com.mrfilefixit.core.domain.file.JobIdGenerator
import com.mrfilefixit.core.domain.file.TempFileStore
import com.mrfilefixit.core.domain.prefs.UserPreferencesRepository
import com.mrfilefixit.core.domain.resume.ResumeRepository
import com.mrfilefixit.core.storage.biodata.FileBiodataRepository
import com.mrfilefixit.core.storage.files.CacheTempFileStore
import com.mrfilefixit.core.storage.files.SafFileRepository
import com.mrfilefixit.core.storage.prefs.DataStoreUserPreferences
import com.mrfilefixit.core.storage.resume.FileResumeRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.UUID
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface StorageModule {
    @Binds
    fun bindTempFileStore(impl: CacheTempFileStore): TempFileStore

    @Binds
    fun bindPreferences(impl: DataStoreUserPreferences): UserPreferencesRepository

    @Binds
    fun bindResumeRepository(impl: FileResumeRepository): ResumeRepository

    @Binds
    fun bindBiodataRepository(impl: FileBiodataRepository): BiodataRepository

    companion object {
        @Provides
        @Singleton
        fun provideFileRepository(files: SafFileRepository, preferences: UserPreferencesRepository): FileRepository =
            DeliveryCountingFileRepository(files, preferences)

        @Provides
        fun provideJobIdGenerator(): JobIdGenerator = JobIdGenerator { UUID.randomUUID().toString() }
    }
}
