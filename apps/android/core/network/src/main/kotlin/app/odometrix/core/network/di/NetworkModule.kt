package app.odometrix.core.network.di

import android.content.Context
import app.odometrix.core.network.AuthSessionStore
import app.odometrix.core.network.LiveTelemetryClient
import app.odometrix.core.network.OdometrixApiClient
import app.odometrix.core.network.OdometrixHttpClientFactory
import app.odometrix.core.network.TinkAuthSessionStore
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
    ): OdometrixHttpClientFactory = OdometrixHttpClientFactory(sessionStore, json)

    @Provides
    @Singleton
    fun provideAuthenticatedOkHttpClient(
        factory: OdometrixHttpClientFactory,
    ): OkHttpClient = factory.buildAuthenticatedOkHttpClient()

    @Provides
    @Singleton
    fun provideOdometrixApiClient(
        factory: OdometrixHttpClientFactory,
        sessionStore: AuthSessionStore,
        json: Json,
    ): OdometrixApiClient = OdometrixApiClient(
        httpClientProvider = { factory.buildKtorClient() },
        sessionStore = sessionStore,
        json = json,
    )

    @Provides
    @Singleton
    fun provideLiveTelemetryClient(
        factory: OdometrixHttpClientFactory,
        sessionStore: AuthSessionStore,
        json: Json,
    ): LiveTelemetryClient = LiveTelemetryClient(
        okHttpClientProvider = { factory.buildAuthenticatedOkHttpClient() },
        sessionStore = sessionStore,
        refreshCoordinator = factory.refreshCoordinator,
        json = json,
    )
}
