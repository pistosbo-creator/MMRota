package com.mmrota.di

import android.content.Context
import com.mmrota.data.db.AppDatabase
import com.mmrota.data.db.RideDao
import com.mmrota.data.db.SettingsDao
import com.mmrota.data.repository.RideRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    /**
     * Mesma instância usada pelo OfferProcessor (AppDatabase.getInstance).
     * Duas instâncias do Room no mesmo arquivo podem causar inconsistência de cache
     * e invalidations duplicadas — por isso o singleton é compartilhado.
     */
    @Provides
    @Singleton
    fun provideAppDatabase(@ApplicationContext context: Context): AppDatabase =
        AppDatabase.getInstance(context)

    @Provides
    @Singleton
    fun provideRideDao(database: AppDatabase): RideDao = database.rideDao()

    @Provides
    @Singleton
    fun provideSettingsDao(database: AppDatabase): SettingsDao = database.settingsDao()

    @Provides
    @Singleton
    fun provideRideRepository(rideDao: RideDao, settingsDao: SettingsDao): RideRepository =
        RideRepository(rideDao, settingsDao)
}
