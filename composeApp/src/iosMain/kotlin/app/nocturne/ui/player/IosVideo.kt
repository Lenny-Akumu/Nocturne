package app.nocturne.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import app.nocturne.player.avAsset
import app.nocturne.player.ms
import app.nocturne.player.msTime
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFoundation.*
import platform.CoreGraphics.CGRectMake
import platform.QuartzCore.CATransaction
import platform.UIKit.UIColor
import platform.UIKit.UIView
import platform.UIKit.UIBlurEffect
import platform.UIKit.UIBlurEffectStyle
import platform.UIKit.UIVisualEffectView
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import kotlin.math.abs

@OptIn(ExperimentalForeignApi::class)
private class PlayerLayerView(val playerLayer: AVPlayerLayer) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    init {
        backgroundColor = UIColor.clearColor
        clipsToBounds = true
        userInteractionEnabled = false
        layer.addSublayer(playerLayer)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        playerLayer.frame = bounds
        CATransaction.commit()
    }
}

// One AVPlayer per url; artwork and backdrop each get their own layer on it.
private class SharedPlayer(val player: AVPlayer) { var refs = 0 }
private val shared = HashMap<String, SharedPlayer>()

@OptIn(ExperimentalForeignApi::class)
private fun acquire(url: String) = shared.getOrPut(url) {
    SharedPlayer(AVPlayer().apply {
        volume = 0f
        avAsset(url)?.let { replaceCurrentItemWithPlayerItem(AVPlayerItem(asset = it)) }
    })
}.also { it.refs++ }

private fun release(url: String) {
    val p = shared[url] ?: return
    if (--p.refs <= 0) {
        shared.remove(url)
        p.player.pause()
        p.player.replaceCurrentItemWithPlayerItem(null)
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
private fun rememberPlayer(url: String, positionMs: Long, playing: Boolean, speed: Float): AVPlayer {
    val player = remember(url) { acquire(url).player }
    DisposableEffect(player) { onDispose { release(url) } }
    LaunchedEffect(player, playing, speed) {
        if (playing) {
            player.play()
            player.rate = speed
        } else player.pause()
    }
    LaunchedEffect(player, positionMs / 1000) {
        if (abs(player.currentTime().ms() - positionMs) > 700) player.seekToTime(msTime(positionMs))
    }
    return player
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun VideoSurface(url: String, positionMs: Long, playing: Boolean, speed: Float, modifier: Modifier, fit: Boolean) {
    val player = rememberPlayer(url, positionMs, playing, speed)
    UIKitView(
        factory = { PlayerLayerView(AVPlayerLayer.playerLayerWithPlayer(player)) },
        modifier = modifier,
        update = {
            it.playerLayer.player = player
            it.playerLayer.videoGravity = if (fit) AVLayerVideoGravityResizeAspect else AVLayerVideoGravityResizeAspectFill
        },
        properties = UIKitInteropProperties(interactionMode = null),
    )
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun VideoBackdrop(url: String, positionMs: Long, playing: Boolean, speed: Float, modifier: Modifier) {
    val player = rememberPlayer(url, positionMs, playing, speed)
    UIKitView(
        factory = {
            PlayerLayerView(AVPlayerLayer.playerLayerWithPlayer(player)).apply {
                val blur = UIVisualEffectView(effect = UIBlurEffect.effectWithStyle(UIBlurEffectStyle.UIBlurEffectStyleDark))
                blur.setAutoresizingMask(UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight)
                blur.setFrame(bounds)
                addSubview(blur)
            }
        },
        modifier = modifier,
        update = {
            it.playerLayer.player = player
            it.playerLayer.videoGravity = AVLayerVideoGravityResizeAspectFill
        },
        properties = UIKitInteropProperties(interactionMode = null),
    )
}
