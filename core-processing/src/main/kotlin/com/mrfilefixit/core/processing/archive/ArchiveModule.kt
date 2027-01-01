package com.mrfilefixit.core.processing.archive

import com.mrfilefixit.core.domain.archive.ArchiveEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Binds the ZIP engine. Kept apart from ProcessingModule so the existing tools' bindings stay untouched. */
@Module
@InstallIn(SingletonComponent::class)
internal interface ArchiveModule {
    @Binds
    @Singleton
    fun bindArchiveEngine(impl: Zip4jArchiveEngine): ArchiveEngine
}
