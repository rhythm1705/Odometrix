package app.riviamigo.core.data.di

import android.content.Context
import androidx.room.Room
import app.riviamigo.core.data.AppPreferencesRepository
import app.riviamigo.core.data.RiviamigoSessionRepository
import app.riviamigo.core.data.TelemetryRepository
import app.riviamigo.core.data.cache.OfflineSnapshotDao
import app.riviamigo.core.data.cache.RiviamigoOfflineDatabase
import app.riviamigo.core.network.AuthSessionStore
import app.riviamigo.core.network.LiveTelemetryClient
import app.riviamigo.core.network.RiviamigoApiClient
import app.riviamigo.core.network.RiviamigoHttpClientFactory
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
        api: RiviamigoApiClient,
        sessionStore: AuthSessionStore,
        httpFactory: RiviamigoHttpClientFactory,
        liveClient: LiveTelemetryClient,
        snapshotDao: OfflineSnapshotDao,
        appPrefs: AppPreferencesRepository,
        json: Json,
    ): RiviamigoSessionRepository = RiviamigoSessionRepository(
        api = api,
        sessionStore = sessionStore,
        httpFactory = httpFactory,
        liveClient = liveClient,
        snapshotDao = snapshotDao,
        appPrefs = appPrefs,
        json = json,
    )

    @Provides
    @Singleton
    fun provideTelemetryRepository(
        api: RiviamigoApiClient,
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
