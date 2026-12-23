package com.plong.core.database.di

import android.content.Context
import androidx.room.Room
import com.plong.core.database.PlongDatabase
import com.plong.core.database.dao.CleanupHistoryDao
import com.plong.core.database.dao.ThermalSampleDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun providePlongDatabase(
        @ApplicationContext context: Context,
    ): PlongDatabase = Room.databaseBuilder(
        context,
        PlongDatabase::class.java,
        PlongDatabase.DATABASE_NAME,
    ).build()

    @Provides
    fun provideCleanupHistoryDao(database: PlongDatabase): CleanupHistoryDao =
        database.cleanupHistoryDao()

    @Provides
    fun provideThermalSampleDao(database: PlongDatabase): ThermalSampleDao =
        database.thermalSampleDao()
}
