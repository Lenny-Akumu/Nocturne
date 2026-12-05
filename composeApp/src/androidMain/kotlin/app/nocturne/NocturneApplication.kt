package app.nocturne

import android.app.Application
import app.nocturne.player.AndroidAudioEngine

class NocturneApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppDirs.root = filesDir
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { th, e ->
            runCatching { app.nocturne.data.Errors.crashed(e) }
            previous?.uncaughtException(th, e)
        }
        AndroidContext.app = this
        val cacheMb = runCatching { app.nocturne.data.SettingsStore().value.cacheSizeMb }.getOrDefault(512)
        AppGraph.init(AndroidAudioEngine(this, cacheMb))
        detectWeakPhone()
        Widgets.start(this)
    }

    // cheap / old phones start with lighter effects
    private fun detectWeakPhone() = runCatching {
        val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
        val mem = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val cores = Runtime.getRuntime().availableProcessors()
        app.nocturne.ui.Perf.weakReason = when {
            am.isLowRamDevice -> "low-RAM device"
            mem.totalMem < 3L * 1024 * 1024 * 1024 -> "${mem.totalMem / (1024 * 1024)} MB RAM"
            am.memoryClass <= 128 -> "memory class ${am.memoryClass}"
            cores <= 4 -> "$cores cores"
            else -> null
        }
        app.nocturne.ui.Perf.weakDevice = app.nocturne.ui.Perf.weakReason != null
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level < TRIM_MEMORY_UI_HIDDEN) return
        runCatching { coil3.SingletonImageLoader.get(this).memoryCache?.let { if (level >= TRIM_MEMORY_BACKGROUND) it.clear() else it.trimToSize(it.maxSize / 2) } }
        runCatching { AppGraph.instance.clearMemoryCaches() }
    }
}
