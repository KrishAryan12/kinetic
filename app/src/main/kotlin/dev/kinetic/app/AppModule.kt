package dev.kinetic.app

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.kinetic.feature.system.SystemActions
import dev.kinetic.health.AuthManager
import dev.kinetic.local.DatabaseHolder
import dev.kinetic.local.Settings
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton fun auth(@ApplicationContext c: Context) = AuthManager(c)
    @Provides @Singleton fun settings(@ApplicationContext c: Context) = Settings(c)
    @Provides @Singleton fun holder(@ApplicationContext c: Context) = DatabaseHolder(c)
    @Provides @Singleton fun repo(h: DatabaseHolder, settings: dev.kinetic.local.Settings) = dev.kinetic.local.HealthRepository(h, settings.profile)
    @Provides @Singleton fun logs(h: DatabaseHolder) = dev.kinetic.local.LogRepository(h)
    @Provides @Singleton fun tracks(h: DatabaseHolder, logs: dev.kinetic.local.LogRepository) = dev.kinetic.local.TrackRepository(h, logs)
    @Provides @Singleton fun trips(h: DatabaseHolder) = dev.kinetic.local.TripRepository(h)
    @Provides @Singleton fun ble(@ApplicationContext c: Context) = dev.kinetic.ble.HeartRateBle(c)
    @Provides @Singleton fun experiments(h: DatabaseHolder, r: dev.kinetic.local.HealthRepository, e: dev.kinetic.local.ExploreRepository) = dev.kinetic.local.ExperimentRepository(h, r, e)
    @Provides @Singleton fun food(@ApplicationContext c: Context, h: DatabaseHolder, logs: dev.kinetic.local.LogRepository) =
        dev.kinetic.local.FoodRepository(h, logs, java.io.File(c.filesDir, "meals"))
    @Provides @Singleton fun recognizer(): dev.kinetic.food.FoodRecognizer = dev.kinetic.food.NanoFoodRecognizer()
    @Provides @Singleton fun openFoodFacts(http: OkHttpClient) = dev.kinetic.food.OpenFoodFacts(http, version = BuildConfig.VERSION_NAME)
    @Provides @Singleton fun calendar(@ApplicationContext c: Context, h: DatabaseHolder, r: dev.kinetic.local.HealthRepository, s: Settings) =
        dev.kinetic.local.CalendarRepository(h, r, s, dev.kinetic.calendar.ProviderCalendarSource(c), dev.kinetic.calendar.FakeCalendarSource())
    @Provides @Singleton fun explore(h: DatabaseHolder, r: dev.kinetic.local.HealthRepository, s: Settings, cal: dev.kinetic.local.CalendarRepository) =
        dev.kinetic.local.ExploreRepository(h, r, s, cal.features)
    @Provides @Singleton fun http(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).callTimeout(45, TimeUnit.SECONDS).build()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ActionsModule {
    @Binds abstract fun actions(impl: WorkSystemActions): SystemActions
    @Binds abstract fun logActions(impl: WorkLogActions): dev.kinetic.feature.log.LogActions
    @Binds abstract fun recordControl(impl: ServiceRecordControl): dev.kinetic.feature.log.RecordControl
    @Binds abstract fun syncTrigger(impl: AppSyncTrigger): dev.kinetic.local.SyncTrigger
}
