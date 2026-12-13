package app.nocturne.player

import android.app.ActivityManager
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Looper
import android.os.Process
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.session.DefaultMediaNotificationProvider
import app.nocturne.AppGraph
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowService
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

// The real NocturneApplication boots (AppGraph + AndroidAudioEngine on a Robolectric ExoPlayer),
// so these run PlaybackService as the app would. onStartCommand is called on the instance directly
// (not through ServiceController.startCommand, which idles the looper afterwards) to check what
// happened by the time it returns: that is what the system's 5-10 s foreground deadline sees.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackServiceForegroundTest {
    private lateinit var controller: ServiceController<PlaybackService>
    private val service get() = controller.get()
    private val shadow: ShadowService get() = shadowOf(service)
    private val mainLooper get() = shadowOf(Looper.getMainLooper())

    @Before
    fun setUp() {
        controller = Robolectric.buildService(PlaybackService::class.java).create()
    }

    @After
    fun tearDown() {
        // releases the MediaSession; Media3 refuses a second session with the same id
        controller.destroy()
        mainLooper.idle()
    }

    private fun mediaButton(code: Int = KeyEvent.KEYCODE_MEDIA_PLAY) =
        Intent(Intent.ACTION_MEDIA_BUTTON)
            .setComponent(ComponentName(service, PlaybackService::class.java))
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, code))

    // Media3's own "start yourself" intent: no action
    private fun startSelf() = Intent().setComponent(ComponentName(service, PlaybackService::class.java))

    /** What ActivityManager.getRunningServices says about us, i.e. the system's view. */
    private fun systemSaysForeground(foreground: Boolean) {
        val info = ActivityManager.RunningServiceInfo().apply {
            this.service = ComponentName(this@PlaybackServiceForegroundTest.service, PlaybackService::class.java)
            pid = Process.myPid()
            this.foreground = foreground
            started = true
        }
        val am = service.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        shadowOf(am).setServices(listOf(info))
    }

    private fun media3Notification(): Notification =
        NotificationCompat.Builder(service, DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID)
            .setSmallIcon(androidx.media3.session.R.drawable.media3_notification_small_icon)
            .setContentTitle("Media3 player notification")
            .build()

    private fun assertPlaceholderUp() {
        assertFalse(shadow.isForegroundStopped, "service should be foreground")
        assertEquals(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID, shadow.lastForegroundNotificationId)
        val n = assertNotNull(shadow.lastForegroundNotification, "no foreground notification")
        assertEquals(DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID, n.channelId)
        assertEquals("Nocturne", n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK, service.foregroundServiceType)
    }

    @Test
    fun mediaButtonWhileNotForeground_goesForegroundWithinOnStartCommand() {
        systemSaysForeground(false)
        service.onStartCommand(mediaButton(), 0, 1)
        assertPlaceholderUp()
    }

    @Test
    fun mediaButtonWithNoRunningServiceInfo_stillGoesForeground() {
        // getRunningServices may not list us at all; the fallback must not assume we're foreground
        service.onStartCommand(mediaButton(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE), 0, 1)
        assertPlaceholderUp()
    }

    @Test
    fun startSelfOnFreshInstance_goesForeground() {
        systemSaysForeground(false)
        service.onStartCommand(startSelf(), 0, 1)
        assertPlaceholderUp()
    }

    @Test
    fun startWhileAlreadyForeground_keepsMedia3Notification() {
        val media3 = media3Notification()
        ServiceCompat.startForeground(
            service, DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID, media3,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
        systemSaysForeground(true)

        service.onStartCommand(mediaButton(), 0, 1)
        service.onStartCommand(startSelf(), 0, 2)

        assertFalse(shadow.isForegroundStopped)
        assertSame(media3, shadow.lastForegroundNotification, "placeholder replaced Media3's notification")
    }

    @Test
    fun staleForegroundType_systemSaysNotForeground_placeholderStillGoesUp() {
        // foregroundServiceType can stay set after stopForeground on some versions; the system's answer wins
        ServiceCompat.startForeground(
            service, DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID, media3Notification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
        systemSaysForeground(false)

        service.onStartCommand(mediaButton(), 0, 1)

        assertPlaceholderUp()
    }

    @Test
    fun otherIntents_doNotForceForeground() {
        systemSaysForeground(false)
        service.onStartCommand(Intent("app.nocturne.SOMETHING_ELSE").setComponent(ComponentName(service, PlaybackService::class.java)), 0, 1)
        assertEquals(null, shadow.lastForegroundNotification)
    }

    @Test
    fun foregroundNotAllowed_withNothingQueued_stopsInsteadOfLingering() {
        systemSaysForeground(false)
        shadow.setThrowInStartForeground(ForegroundServiceStartNotAllowedException("background start"))

        service.onStartCommand(mediaButton(), 0, 1)
        mainLooper.idle()

        assertTrue(shadow.isStoppedBySelf, "service kept running without a foreground")
    }

    @Test
    fun placeholderDroppedAfterTenSeconds_whenNothingPlays() {
        systemSaysForeground(false)
        service.onStartCommand(mediaButton(), 0, 1)
        assertPlaceholderUp()

        mainLooper.idleFor(Duration.ofSeconds(9))
        assertFalse(shadow.isStoppedBySelf, "stopped before the placeholder window ran out")

        mainLooper.idleFor(Duration.ofSeconds(2))
        assertTrue(shadow.isForegroundStopped, "placeholder still up after 10 s")
        assertTrue(shadow.notificationShouldRemoved, "placeholder notification left behind")
        assertTrue(shadow.isStoppedBySelf, "empty service kept running after the placeholder went")
    }

    @Test
    fun taskRemovedWhilePaused_stopsService() {
        systemSaysForeground(false)
        service.onStartCommand(startSelf(), 0, 1)
        mainLooper.idle()
        assertFalse(AppGraph.instance.player.state.value.isPlaying)

        service.onTaskRemoved(null)
        mainLooper.idle()

        assertTrue(shadow.isStoppedBySelf, "service lingered after the task was swiped away")
    }
}
