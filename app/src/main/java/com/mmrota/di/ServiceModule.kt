package com.mmrota.di

import android.content.Context
import com.mmrota.service.NotificationService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ServiceModule {
    @Provides
    @Singleton
    fun provideNotificationService(@ApplicationContext context: Context): NotificationService =
        NotificationService(context)
}
