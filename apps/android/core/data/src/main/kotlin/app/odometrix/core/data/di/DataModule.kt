package app.odometrix.core.data.di

import android.content.Context
import androidx.room.Room
import app.odometrix.core.data.AppPreferencesRepository
import app.odometrix.core.data.OdometrixSessionRepository
import app.odometrix.core.data.TelemetryRepository
import app.odometrix.core.data.cache.OfflineSnapshotDao
import app.odometrix.core.data.cache.RiviamigoOfflineDatabase
import app.odometrix.core.model.AppEnvironmentConfig
import app.odometrix.core.network.AuthSessionStore
import app.odometrix.core.network.LiveTelemetryClient
import app.odometrix.core.network.OdometrixApiClient
import app.odometrix.core.network.OdometrixHttpClientFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun provideOfflineDatabase(@ApplicationContext context: Context): RiviamigoOfflineDatabase =
        Room.databaseBuilder(
            context,
            RiviamigoOfflineDatabase::class.java,
            "riviamigo_offline_cache.db",
        ).fallbackToDestructiveMigration(dropAllTables = true).build()

    @Provides
    fun provideSnapshotDao(db: RiviamigoOfflineDatabase): OfflineSnapshotDao = db.snapshotDao()

    @Provides
    @Singleton
    fun provideAppPreferencesRepository(
        @ApplicationContext context: Context,
    ): AppPreferencesRepository = AppPreferencesRepository(context)

    @Provides
    @Singleton
    fun provideSessionRepository(
        api: OdometrixApiClient,
        sessionStore: AuthSessionStore,
        httpFactory: OdometrixHttpClientFactory,
        liveClient: LiveTelemetryClient,
        snapshotDao: OfflineSnapshotDao,
        appPrefs: AppPreferencesRepository,
        envConfig: AppEnvironmentConfig,
        json: Json,
    ): OdometrixSessionRepository = OdometrixSessionRepository(
        api = api,
        sessionStore = sessionStore,
        httpFactory = httpFactory,
        liveClient = liveClient,
        snapshotDao = snapshotDao,
        appPrefs = appPrefs,
        envConfig = envConfig,
        json = json,
    )

    @Provides
    @Singleton
    fun provideTelemetryRepository(
        api: OdometrixApiClient,
        sessionStore: AuthSessionStore,
        snapshotDao: OfflineSnapshotDao,
        json: Json,
    ): TelemetryRepository = TelemetryRepository(
        api = api,
        sessionStore = sessionStore,
        snapshotDao = snapshotDao,
        json = json,
    )
}
