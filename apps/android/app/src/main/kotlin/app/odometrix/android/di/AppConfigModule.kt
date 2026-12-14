package app.odometrix.android.di

import app.odometrix.android.BuildConfig
import app.odometrix.core.model.AppEnvironmentConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppConfigModule {
    @Provides
    @Singleton
    fun provideAppEnvironmentConfig(): AppEnvironmentConfig = AppEnvironmentConfig(
        environment = BuildConfig.ENVIRONMENT_NAME,
        defaultServerUrl = BuildConfig.DEFAULT_API_BASE_URL,
        defaultServerLabel = BuildConfig.DEFAULT_SERVER_LABEL,
    )
}
