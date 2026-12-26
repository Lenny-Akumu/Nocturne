package app.nocturne

import app.nocturne.data.userMessage
import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.nocturne.model.MediaEntry
import app.nocturne.player.PlaybackService
import app.nocturne.ui.App
import app.nocturne.ui.Screen
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var controller: ListenableFuture<MediaController>? = null
    private var refreshJob: kotlinx.coroutines.Job? = null
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private var audioCallback: ((Boolean) -> Unit)? = null
    private val audioPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        audioCallback?.invoke(ok)
        audioCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        app.nocturne.source.LocalAudioPermission.launcher = { perm, cb -> audioCallback = cb; audioPermission.launch(perm) }
        setContent { App() }
        refreshJob = RefreshRate.observe(this)
        handleIntent(intent)
    }

    override fun onDestroy() {
        refreshJob?.cancel()
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        AppGraph.instance.sync.foreground.value = true
        AppForeground.visible.value = true
        app.nocturne.ui.Perf.hidden = false
        controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
    }

    override fun onStop() {
        AppGraph.instance.sync.foreground.value = false
        AppForeground.visible.value = false
        app.nocturne.ui.Perf.hidden = true
        app.nocturne.data.Persist.flushAll()
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent?.getStringExtra(app.nocturne.data.SOCIAL_EXTRA)?.let { tag ->
            intent.removeExtra(app.nocturne.data.SOCIAL_EXTRA)
            // reopened from recents: not a tap on the notification
            if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0)
                AppGraph.instance.navigator.push(if (tag == app.nocturne.data.REQUESTS_TAG) Screen.Friends else Screen.Chat(tag))
            return
        }
        if (intent?.data?.scheme == "nocturne" && intent.data?.host in setOf("join", "pair", "open")) {
            intent.dataString?.let { app.nocturne.party.PartyLinks.handle(it) }
            return
        }
        if (intent?.data?.scheme == "nocturne") {
            intent.dataString?.let { url ->
                // No waiting sign-in (process was killed while in the browser): finish it here.
                if (AuthRedirect.pending?.complete(url) != true && intent.data?.host == "spotify-callback") {
                    val graph = AppGraph.instance
                    graph.scope.launch { runCatching { graph.spotify.completeSignIn(url) }.onFailure { e -> e.userMessage()?.let(graph::toast) } }
                } else if (intent.data?.host == "auth-callback" && AuthRedirect.pending == null) {
                    val graph = AppGraph.instance
                    graph.scope.launch { runCatching { graph.cloud.completeGoogle(url) }.onFailure { e -> e.userMessage()?.let(graph::toast) } }
                }
            }
            return
        }
        val text = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        val url = Regex("https?://\\S+").find(text)?.value ?: return
        if (app.nocturne.party.PartyLinks.handle(url)) return
        val graph = AppGraph.instance
        graph.scope.launch {
            when (val entry = runCatching { graph.openUrl(url) }.getOrNull()) {
                is MediaEntry.Song -> graph.player.playTrack(entry.track)
                is MediaEntry.Collection -> graph.navigator.push(Screen.Collection(entry.ref))
                null -> Unit
            }
        }
    }
}
