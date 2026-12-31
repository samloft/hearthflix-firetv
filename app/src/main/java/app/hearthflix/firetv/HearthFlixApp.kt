package app.hearthflix.firetv

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import app.hearthflix.firetv.data.api.ClientIdentity
import app.hearthflix.firetv.data.api.StreamFlixApi
import app.hearthflix.firetv.data.auth.KeystoreSecretStore
import app.hearthflix.firetv.data.auth.SessionRepository
import app.hearthflix.firetv.playback.readCapabilities
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import coil3.util.DebugLogger
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath

/** Holds the objects that live as long as the app does. */
class HearthFlixApp : Application(), SingletonImageLoader.Factory {
    val sessions: SessionRepository by lazy { SessionRepository(KeystoreSecretStore(this)) }

    /** Outlives every screen, so a final position still reaches the server after the player has closed. */
    val background = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val playerPrefs: SharedPreferences by lazy { getSharedPreferences("player", Context.MODE_PRIVATE) }

    /** Read again each time, because the TV or amplifier can change. */
    fun capabilities() = readCapabilities(this)

    val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private val identity by lazy {
        ClientIdentity(
            deviceId = deviceId(),
            deviceName = Settings.Global.getString(contentResolver, "device_name")?.takeIf { it.isNotBlank() }
                ?: "${Build.MANUFACTURER} ${Build.MODEL}",
            appName = "HearthFlix for Fire TV",
            appVersion = BuildConfig.VERSION_NAME,
        )
    }

    /** The Fire TV Stick has 1 GB of memory, so pictures get a small share and the disk holds the rest. */
    override fun newImageLoader(context: Context): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.2).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("artwork").toOkioPath()).maxSizeBytes(150L * 1024 * 1024).build() }
        .crossfade(200)
        .apply { if (BuildConfig.DEBUG) logger(DebugLogger()) }
        .build()

    fun api(serverUrl: String) = StreamFlixApi(http, serverUrl, identity)

    /** One random ID per install. The prefix is the one StreamFlix expects from custom clients. */
    private fun deviceId(): String {
        val prefs = getSharedPreferences("device", Context.MODE_PRIVATE)
        return prefs.getString("id", null) ?: "sf-client-${UUID.randomUUID()}".also {
            prefs.edit().putString("id", it).apply()
        }
    }
}
