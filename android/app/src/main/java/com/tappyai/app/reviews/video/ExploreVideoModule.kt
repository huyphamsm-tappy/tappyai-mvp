package com.tappyai.app.reviews.video

import com.tappyai.app.reviews.data.ClipMetadata
import com.tappyai.app.reviews.video.overlay.OverlayRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** For Compose surfaces that have no ViewModel (the feed's player asks for playback through this). */
@dagger.hilt.EntryPoint
@InstallIn(SingletonComponent::class)
interface ExploreVideoEntryPoint {
    fun remote(): ExploreVideoRemote
    fun downloader(): ExploreVideoDownloader
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ExploreVideoBindModule {
    @Binds
    @Singleton
    abstract fun bindRemote(impl: ExploreVideoClient): ExploreVideoRemote
}

@Module
@InstallIn(SingletonComponent::class)
object ExploreVideoProvideModule {
    /** One instance: it carries the "the server said 404 a moment ago" memory ([CapabilityGate]). */
    @Provides
    @Singleton
    fun provideUploader(remote: ExploreVideoRemote): ExploreVideoUploader =
        ExploreVideoUploader(remote, neutralize = { ClipMetadata.neutralize(it) })

    @Provides
    fun provideDownloader(remote: ExploreVideoRemote): ExploreVideoDownloader = ExploreVideoDownloader(remote)

    @Provides
    fun provideOverlayRepository(remote: ExploreVideoRemote): OverlayRepository = OverlayRepository(remote)
}
