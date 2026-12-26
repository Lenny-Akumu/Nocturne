package app.nocturne

import android.app.Application
import app.nocturne.player.AndroidAudioEngine

class NocturneApplication : Application() {
    override fun onCreate() {
        val t0 = android.os.SystemClock.uptimeMillis()
        super.onCreate()
        AppDirs.root = filesDir
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { th, e ->
            runCatching { app.nocturne.data.Errors.crashed(e) }
            previous?.uncaughtException(th, e)
        }
        AndroidContext.app = this
        val cacheMb = runCatching { app.nocturne.data.SettingsStore().value.cacheSizeMb }.getOrDefault(512)
        // the process also starts without a screen (widget, media button, job)
        AppForeground.visible.value = false
        AppGraph.init(AndroidAudioEngine(this, cacheMb))
        SocialJob.follow(this)
        detectWeakPhone()
        Widgets.start(this)
        // cold start budget: a media button start has to reach startForeground in 5-10 s
        val now = android.os.SystemClock.uptimeMillis()
        runCatching {
            app.nocturne.data.AppLog.i("app", "init ${now - t0} ms, ${now - android.os.Process.getStartUptimeMillis()} ms since process start")
        }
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
