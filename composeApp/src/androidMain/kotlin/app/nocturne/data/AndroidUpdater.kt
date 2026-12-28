package app.nocturne.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import app.nocturne.AndroidContext
import app.nocturne.AppForeground
import app.nocturne.downloadFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

actual suspend fun downloadAndInstall(url: String, fileName: String, size: Long, sha256: String?, onProgress: (Float) -> Unit) {
    val ctx = AndroidContext.app
    if (!ctx.packageManager.canRequestPackageInstalls()) {
        askToInstall(ctx)
        if (!ctx.packageManager.canRequestPackageInstalls()) error(app.nocturne.i18n.t("Allow Nocturne to install apps, then tap Update again"))
    }
    // the release tag from the link keeps versions apart, so a finished file can be used again
    val tag = url.substringAfter("/download/", "").substringBefore('/')
    val dir = File(ctx.cacheDir, "updates")
    val file = File(dir, if (tag.isEmpty()) fileName else "$tag-$fileName")
    withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { if (it != file) it.delete() }
        if (tag.isEmpty() || (size > 0 && file.length() != size) || !isOurApk(ctx, file)) downloadFile(url, file, onProgress)
        checkSignedHash(file, sha256)
        if (!isOurApk(ctx, file)) { file.delete(); error(app.nocturne.i18n.t("Download failed")) }
    }
    // Android drops an installer opened from the background: wait until the app is back in front
    if (!AppForeground.visible.value) {
        notifyUpdateReady(tag.removePrefix("v"))
        AppForeground.awaitVisible()
        delay(400)
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
    ctx.startActivity(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

private fun isOurApk(ctx: Context, file: File): Boolean =
    file.isFile && runCatching { ctx.packageManager.getPackageArchiveInfo(file.path, 0)?.packageName == ctx.packageName }.getOrDefault(false)

/** Opens the "install unknown apps" switch and comes back once the person does. */
private suspend fun askToInstall(ctx: Context) {
    runCatching {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure { return }
    withTimeoutOrNull(4000) { AppForeground.visible.first { !it } }
    AppForeground.awaitVisible()
    delay(300)
}

private const val CHANNEL = "updates"
private const val NOTIFICATION_ID = 4210

private fun manager(): android.app.NotificationManager? {
    val ctx = AndroidContext.app
    val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return null
    if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
        nm.createNotificationChannel(android.app.NotificationChannel(CHANNEL, app.nocturne.i18n.t("App updates"), android.app.NotificationManager.IMPORTANCE_DEFAULT))
    }
    return nm
}

private fun openApp(): android.app.PendingIntent {
    val ctx = AndroidContext.app
    val intent = Intent(ctx, app.nocturne.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    return android.app.PendingIntent.getActivity(ctx, 7, intent, android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
}

actual fun notifyUpdateAvailable(version: String, notes: String) {
    val nm = manager() ?: return
    val n = androidx.core.app.NotificationCompat.Builder(AndroidContext.app, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_sys_download_done)
        .setContentTitle(app.nocturne.i18n.t("Nocturne %s is available", version))
        .setContentText(app.nocturne.i18n.t("Tap to update"))
        .setContentIntent(openApp())
        .setAutoCancel(true)
        .build()
    runCatching { nm.notify(NOTIFICATION_ID, n) }
}

actual fun notifyUpdateProgress(version: String, progress: Float?) {
    val nm = manager() ?: return
    if (progress == null) {
        nm.cancel(NOTIFICATION_ID)
        return
    }
    val n = androidx.core.app.NotificationCompat.Builder(AndroidContext.app, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(app.nocturne.i18n.t("Downloading Nocturne %s", version))
        .setContentText("${(progress * 100).toInt()}%")
        .setProgress(100, (progress * 100).toInt(), false)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(openApp())
        .build()
    runCatching { nm.notify(NOTIFICATION_ID, n) }
}

private fun notifyUpdateReady(version: String) {
    val nm = manager() ?: return
    val n = androidx.core.app.NotificationCompat.Builder(AndroidContext.app, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_sys_download_done)
        .setContentTitle(app.nocturne.i18n.t("Nocturne %s is downloaded", version))
        .setContentText(app.nocturne.i18n.t("Tap to install"))
        .setContentIntent(openApp())
        .setAutoCancel(true)
        .build()
    runCatching { nm.notify(NOTIFICATION_ID, n) }
}

actual fun notifyRelease(title: String, text: String) {
    val ctx = AndroidContext.app
    val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return
    if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel("releases") == null) {
        nm.createNotificationChannel(android.app.NotificationChannel("releases", app.nocturne.i18n.t("New releases"), android.app.NotificationManager.IMPORTANCE_DEFAULT))
    }
    val n = androidx.core.app.NotificationCompat.Builder(ctx, "releases")
        .setSmallIcon(app.nocturne.R.drawable.ic_notification)
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
        .setContentIntent(openApp())
        .setAutoCancel(true)
        .build()
    runCatching { nm.notify(4300 + (title.hashCode() and 0xff), n) }
}

actual fun notifySocial(tag: String, title: String, text: String) {
    val ctx = AndroidContext.app
    val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return
    if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel("social") == null) {
        nm.createNotificationChannel(android.app.NotificationChannel("social", app.nocturne.i18n.t("Messages and friend requests"), android.app.NotificationManager.IMPORTANCE_HIGH))
    }
    val open = Intent(ctx, app.nocturne.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(SOCIAL_EXTRA, tag)
    val n = androidx.core.app.NotificationCompat.Builder(ctx, "social")
        .setSmallIcon(app.nocturne.R.drawable.ic_notification)
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
        .setCategory(if (tag == REQUESTS_TAG) androidx.core.app.NotificationCompat.CATEGORY_SOCIAL else androidx.core.app.NotificationCompat.CATEGORY_MESSAGE)
        .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
        .setContentIntent(android.app.PendingIntent.getActivity(ctx, tag.hashCode(), open, android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT))
        .setAutoCancel(true)
        .build()
    runCatching { nm.notify(tag, SOCIAL_ID, n) }
}

actual fun clearSocialNotice(tag: String) {
    runCatching { AndroidContext.app.getSystemService(android.app.NotificationManager::class.java)?.cancel(tag, SOCIAL_ID) }
}

actual fun askSocialNotices() = Unit

const val SOCIAL_EXTRA = "social"
private const val SOCIAL_ID = 4400

actual fun isUpdateAsset(name: String): Boolean = name.endsWith(".apk")

actual val patchListName: String? = null

// a phone installs whole packages only
actual suspend fun applyPatch(listUrl: String, sha256: String?, onProgress: (Float) -> Unit): Boolean = false

actual fun ed25519Verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean =
    BcEd25519.verify(publicKey, message, signature)
