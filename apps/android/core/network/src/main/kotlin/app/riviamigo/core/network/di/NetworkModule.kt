package app.riviamigo.core.network.di

import android.content.Context
import app.riviamigo.core.network.AuthSessionStore
import app.riviamigo.core.network.LiveTelemetryClient
import app.riviamigo.core.network.RiviamigoApiClient
import app.riviamigo.core.network.RiviamigoHttpClientFactory
import app.riviamigo.core.network.TinkAuthSessionStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        explicitNulls = false
    }

    @Provides
    @Singleton
    fun provideAuthSessionStore(
        @ApplicationContext context: Context,
        json: Json,
    ): AuthSessionStore = TinkAuthSessionStore(context, json)

    @Provides
    @Singleton
    fun provideHttpClientFactory(
        sessionStore: AuthSessionStore,
        json: Json,
    ): RiviamigoHttpClientFactory = RiviamigoHttpClientFactory(sessionStore, json)

    @Provides
    @Singleton
    fun provideAuthenticatedOkHttpClient(
        factory: RiviamigoHttpClientFactory,
    ): OkHttpClient = factory.buildAuthenticatedOkHttpClient()

    @Provides
    @Singleton
    fun provideRiviamigoApiClient(
        factory: RiviamigoHttpClientFactory,
        sessionStore: AuthSessionStore,
        json: Json,
    ): RiviamigoApiClient = RiviamigoApiClient(
        httpClientProvider = { factory.buildKtorClient() },
        sessionStore = sessionStore,
        json = json,
    )

    @Provides
    @Singleton
    fun provideLiveTelemetryClient(
        factory: RiviamigoHttpClientFactory,
        sessionStore: AuthSessionStore,
        json: Json,
    ): LiveTelemetryClient = LiveTelemetryClient(
        okHttpClientProvider = { factory.buildAuthenticatedOkHttpClient() },
        sessionStore = sessionStore,
        refreshCoordinator = factory.refreshCoordinator,
        json = json,
    )
}
