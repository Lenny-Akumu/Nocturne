package app.nocturne.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.math.sin

/** "67" in search: the whole screen tips like scales for 2 s (right corner up, then left). */
object SixSeven {
    var id by mutableIntStateOf(0)
        private set

    private var played = 0
    private var lastQuery = ""

    fun go() { id++; app.nocturne.data.Achievements.unlock("sixseven") }

    // only when the text turns into 67, not every time the search screen is rebuilt
    fun onQuery(q: String) {
        val now = q.trim()
        if (now == "67" && lastQuery != "67") go()
        lastQuery = now
    }

    // a rebuilt screen must not replay a swing that already ran
    internal fun claim(id: Int): Boolean {
        if (id <= played) return false
        played = id
        return true
    }
}

@Composable
fun rememberSixSevenTilt(): Float {
    val id = SixSeven.id
    val t = remember { Animatable(0f) }
    LaunchedEffect(id) {
        if (id == 0 || !SixSeven.claim(id)) return@LaunchedEffect
        t.snapTo(0f)
        t.animateTo(1f, tween(2000, easing = LinearEasing))
        t.snapTo(0f)
    }
    val v = t.value
    if (v <= 0f || v >= 1f) return 0f
    // four swings, easing out at the end
    return -5f * sin(v * 4f * kotlin.math.PI.toFloat()) * (1f - v * v)
}
