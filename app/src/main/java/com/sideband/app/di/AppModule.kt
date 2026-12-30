package com.sideband.app.di

import android.content.Context
import androidx.room.Room
import androidx.work.WorkManager
import com.sideband.app.data.db.ExportDao
import com.sideband.app.data.db.LoopDao
import com.sideband.app.data.db.MarkerDao
import com.sideband.app.data.db.SearchHistoryDao
import com.sideband.app.data.db.SidebandDatabase
import com.sideband.app.data.db.TrackDao
import com.sideband.app.data.source.NewPipeAudioSourceRepository
import com.sideband.app.domain.repository.AudioSourceRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): SidebandDatabase =
        Room.databaseBuilder(context, SidebandDatabase::class.java, "sideband.db")
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides fun provideTrackDao(db: SidebandDatabase): TrackDao = db.trackDao()
    @Provides fun provideExportDao(db: SidebandDatabase): ExportDao = db.exportDao()
    @Provides fun provideLoopDao(db: SidebandDatabase): LoopDao = db.loopDao()
    @Provides fun provideMarkerDao(db: SidebandDatabase): MarkerDao = db.markerDao()
    @Provides fun provideSearchHistoryDao(db: SidebandDatabase): SearchHistoryDao = db.searchHistoryDao()

    @Provides
    @Singleton
    fun provideWorkManager(@ApplicationContext context: Context): WorkManager =
        WorkManager.getInstance(context)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    @Singleton
    abstract fun bindAudioSourceRepository(
        impl: NewPipeAudioSourceRepository,
    ): AudioSourceRepository
}
