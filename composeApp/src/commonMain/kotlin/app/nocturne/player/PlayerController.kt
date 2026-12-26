package app.nocturne.player

import app.nocturne.model.onlyWordChars
import app.nocturne.data.suggestSources
import app.nocturne.data.suggests
import app.nocturne.data.suggestOff
import app.nocturne.data.primarySource
import app.nocturne.data.userMessage
import app.nocturne.data.isCancellation
import app.nocturne.data.isPodcast
import app.nocturne.FileStore
import app.nocturne.data.Feature
import app.nocturne.data.Library
import app.nocturne.data.has
import app.nocturne.data.SettingsStore
import app.nocturne.data.has
import app.nocturne.model.ResolvedStream
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.nowMillis
import app.nocturne.source.MusicProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class RepeatMode { OFF, ALL, ONE }

data class PlayerState(
    val queue: List<Track> = emptyList(),
    val index: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    /** Smart shuffle: recommendations mixed into the shuffled queue, marked by key. */
    val smartShuffle: Boolean = false,
    val smartPicks: Set<String> = emptySet(),
    val repeat: RepeatMode = RepeatMode.OFF,
    val error: String? = null,
    val sleepAtMs: Long? = null,
    val sleepAfterTrack: Boolean = false,
    val queueTitle: String? = null,
    /** Audio comes from an official instrumental (vocal remover on); metadata stays the original track's. */
    val instrumental: Boolean = false,
    /** Connected to another device: this one is only a remote, audio plays there. */
    val remoteName: String? = null,
    /** The current song plays in another app (Spotify). */
    val externalName: String? = null,
    /** Speed the audio actually plays at (podcast and listen-together speeds included). */
    val speed: Float = 1f,
) {
    val current: Track? get() = queue.getOrNull(index)
    val hasNext: Boolean get() = index < queue.lastIndex || repeat == RepeatMode.ALL
    val hasPrevious: Boolean get() = index > 0 || positionMs > 3000
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/** Where playback goes while connected to another device. */
interface RemoteOutput {
    val name: String
    fun send(op: String, ms: Long = 0, vol: Float = -1f)
    fun load(queue: List<Track>, index: Int, ms: Long, play: Boolean, title: String?)
}

@Serializable
private data class SavedQueue(val queue: List<Track>, val index: Int, val positionMs: Long, val title: String? = null)

class PlayerController(
    private val engine: AudioEngine,
    private val providers: Map<Source, MusicProvider>,
    private val settings: SettingsStore,
    private val library: Library,
    private val scope: CoroutineScope,
) : EngineListener {
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var originalOrder: List<Track> = emptyList()
    private var loadJob: Job? = null
    private var radioJob: Job? = null
    private val recovery = Recovery()
    private var loadingKey: String? = null
    private var loadedKey: String? = null
    private var pendingPlay: Boolean? = null
    private var pendingStartMs: Long? = null
    // read from engine threads too (VLC calls back on its own)
    @kotlin.concurrent.Volatile private var loadGen = 0
    private var endedGen = -1
    @kotlin.concurrent.Volatile private var failStreak = 0
    private var synced = false
    private val json = Json { ignoreUnknownKeys = true }
    private val instrumentals = Instrumentals(providers, scope)
    val matcher = TrackMatcher { providers[it] }
    private val radioGather = RadioGather(providers, { settings.value.suggestSources }, matcher, off = { settings.value.suggestOff })
    private var lastVocal = settings.value.vocalRemover
    private var swapJob: Job? = null
    private var audioTrack: Track? = null // what the engine really plays (the instrumental or the track itself)

    var external: ExternalPlayer? = null
    var notify: (String) -> Unit = { showMessage(it) }
    private var extKey: String? = null
    private var extJob: Job? = null
    private var extNoticed: String? = null
    private val extClock = ExternalClock()
    // last time play was asked of the other app; its old song showing up meanwhile isn't "something else"
    private var extSince = 0L
    // played here after the other app let it down: don't hand this one back to it
    private var extSkip: String? = null
    private var extSkipAt = 0L
    private val ext: ExternalPlayer? get() = external?.takeIf { extKey != null && extKey == _state.value.current?.key }
    // a play / start on its way to the other app: what it reports until then is from before
    private var extBusy = 0
    // the other app has really reported the current song (not just "loaded paused, nothing sent yet")
    private var extHeard = false
    // a command just went out: ask the other app again soon, however slow the polling is
    @kotlin.concurrent.Volatile private var extPollSoon = false
    // the song after the other app's one, opened paused here so the handover has no gap
    @kotlin.concurrent.Volatile private var handoff: String? = null
    private val outside: Boolean get() = remote != null || ext != null
    private var userPaused = false
    private var endWatch: String? = null
    private class Overlap(val at: Long, val len: Long)
    // crossfade in progress: the previous song still fades out under the current one
    private var overlap: Overlap? = null
    private var overlapKey: String? = null
    // gapless: the next song the engine has ready to follow this one
    private var armedKey: String? = null
    // a song whose playback broke: it ends the old way, the readied next one may be what broke
    private var noGapless: String? = null
    private var stuckTicks = 0
    // Quick start: the restored song sits open and paused in the engine; its own start-up events aren't the user's
    @kotlin.concurrent.Volatile private var preloaded: String? = null

    private val loudness = LoudnessMemory({ FileStore.read(LOUDNESS_FILE) }, { FileStore.write(LOUDNESS_FILE, it) })
    // batched; Persist.flushAll on exit writes what's still pending
    private val loudnessSave = app.nocturne.data.Persist(LOUDNESS_FILE, 10_000) { loudness.encode() ?: "[]" }

    init {
        scope.launch { while (true) { DspControl.extraDelayMs = btDelayMs(); delay(2000) } }
        engine.setListener(this)
        engine.setVolume(settings.value.volume)
        setUpLoudness()
        applyAudioSettings()
        restore()
        warmUp()
        scope.launch {
            var applied = -1f
            var advancedFor: String? = null
            var djFor: String? = null
            var djFrom = -1L
            while (isActive) {
                // 20 Hz only for crossfades and the alarm swell; otherwise 4 checks a second are plenty
                delay(if (settings.value.crossfadeSec > 0 || wakeAt > 0) 50 else 250)
                val s = settings.value
                EvenLoudness.enabled = s.has(Feature.EVEN_LOUDNESS)
                val st = _state.value
                val cf = s.crossfadeSec * 1000L
                armGapless()
                val live = cf > 0 && st.isPlaying && !outside
                if (!live) DspControl.sweep = 0f
                var d = 0L
                var p = 0L
                if (live) {
                    // some streams report no length until late: fall back to the track's own
                    d = engine.durationMs.takeIf { it > 0 } ?: st.current?.durationMs ?: 0L
                    p = engine.positionMs
                    val left = d - p
                    // DJ transition: wait for a bass hit near the mix point so the fade starts on the beat
                    val key0 = st.current?.key
                    if (djFor != key0) { djFor = key0; djFrom = -1L }
                    if (djFrom < 0 && d > cf * 2 && st.repeat != RepeatMode.ONE && left <= cf) {
                        val beat = DspControl.msSinceBeat()
                        if ((beat != null && beat < 90) || left <= cf - 700) {
                            djFrom = left
                            // the next song starts under this one's last seconds and they flow into each other
                            if (overlap == null && overlapNext(left)) { djFor = _state.value.current?.key; djFrom = -1L; p = 0L }
                        }
                    }
                }
                val vol = if (muted) 0f else s.volume
                val ov = overlap
                val target = when {
                    ov != null -> {
                        val k = ((nowMillis() - ov.at).toFloat() / ov.len).coerceIn(0f, 1f)
                        DspControl.sweep = 0f
                        engine.setOutgoingVolume(vol * kotlin.math.cos(k * kotlin.math.PI.toFloat() / 2))
                        if (k >= 1f) { engine.endOutgoing(); overlap = null }
                        vol * kotlin.math.sin(k * kotlin.math.PI.toFloat() / 2)
                    }
                    muted -> 0f
                    !live -> s.volume
                    else -> {
                        val left = d - p
                        val span = if (djFrom > 0) djFrom.toFloat() else cf.toFloat()
                        val out = if (djFrom > 0) (left.toFloat() / span).coerceIn(0f, 1f) else 1f
                        // a song that came in under the previous one is already at full volume
                        val inn = if (st.current?.key == overlapKey) 1f else (p.toFloat() / (cf / 2f)).coerceIn(0f, 1f)
                        // bass swap: the outgoing song loses its low end first, the next one gets it back
                        DspControl.sweep = (maxOf(1f - out, 1f - inn) * 1.15f).coerceIn(0f, 0.92f)
                        // faded out: skip the silent tail and bring the next song in
                        val key = st.current?.key
                        if (d > cf * 2 && left in 1..250 && key != null && advancedFor != key && !synced && loadingKey == null) {
                            advancedFor = key
                            onEnded()
                        }
                        // equal-power curves sound smoother than linear
                        s.volume * kotlin.math.sin(minOf(out, inn) * kotlin.math.PI.toFloat() / 2)
                    }
                }
                // sleep timer: the last 30 s fade out instead of a sudden stop
                val sleepLeft = st.sleepAtMs?.let { it - nowMillis() }
                var level = if (sleepLeft != null && sleepLeft < SLEEP_FADE_MS) target * (sleepLeft.toFloat() / SLEEP_FADE_MS).coerceIn(0f, 1f) else target
                // wake-up alarm: a gentle one-minute swell
                if (wakeAt > 0) {
                    val k = (nowMillis() - wakeAt).toFloat() / WAKE_FADE_MS
                    if (k >= 1f) wakeAt = 0 else level *= k.coerceIn(0.03f, 1f)
                }
                if (kotlin.math.abs(level - applied) > 0.005f) {
                    engine.setVolume(level)
                    applied = level
                }
            }
        }
        scope.launch {
            var tick = 0
            while (isActive) {
                delay(500)
                val s = _state.value
                // nothing loaded yet (restored queue, failed load): the engine's position isn't this song's
                if (s.current != null && loadingKey == null && !outside && loadedKey == s.current?.key) {
                    _state.update { it.copy(positionMs = engine.positionMs, durationMs = engine.durationMs.takeIf { d -> d > 0 } ?: it.current?.durationMs ?: 0) }
                }
                s.sleepAtMs?.let { if (nowMillis() >= it) { pause(); _state.update { st -> st.copy(sleepAtMs = null) } } }
                // the stream ran out without an "ended" event (VLC reports some as stopped): move on anyway
                val d = engine.durationMs
                val key = s.current?.key
                if (key != null && !s.isPlaying && !userPaused && loadingKey == null && loadedKey == key && !outside && !synced && d > 5000 && engine.positionMs >= d - 1500 && endWatch != key) {
                    if (++stuckTicks >= 3) { stuckTicks = 0; endWatch = key; onEnded() }
                } else stuckTicks = 0
                if (++tick % 20 == 0 && s.isPlaying) save()
            }
        }
    }

    fun play(tracks: List<Track>, startIndex: Int = 0, title: String? = null, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        // own copy: callers may keep changing the list they passed
        val filtered = filterExplicit(tracks).toList()
        if (filtered.isEmpty()) return
        val tapped = tracks.getOrNull(startIndex)
        // a song listed twice: start the copy that was tapped, not the first one
        val start = (filtered.indexOfFirst { it === tapped }.takeIf { it >= 0 } ?: filtered.indexOfFirst { it.key == tapped?.key }).coerceAtLeast(0)
        originalOrder = filtered
        synced = false
        newQueue()
        val queue = if (shuffle) {
            if (smarter) Shuffle.startingWith(filtered, start, recent = recentKeys())
            else {
                val first = filtered[start]
                listOf(first) + (filtered - first).shuffled()
            }
        } else filtered
        _state.update { it.copy(queue = queue, index = if (shuffle) 0 else start, shuffle = shuffle, smartShuffle = false, smartPicks = emptySet(), queueTitle = title, error = null) }
        loadCurrent(0, true)
    }

    fun playTrack(track: Track) = play(listOf(track), 0, null)

    // Listen-together guest: plays [track] alone; startAt() is read once the stream is resolved so the start lands on the host's position.
    fun playSynced(track: Track, title: String, playing: Boolean, startAt: () -> Long) {
        originalOrder = listOf(track)
        synced = true
        newQueue()
        _state.update { it.copy(queue = listOf(track), index = 0, shuffle = false, smartShuffle = false, smartPicks = emptySet(), queueTitle = title, error = null) }
        loadCurrent(startAt(), playing, startAt)
    }

    // Device handoff: loads [tracks] at [index], starting at [startMs].
    fun playQueue(given: List<Track>, index: Int, startMs: Long, playWhenReady: Boolean, title: String? = null) {
        val tracks = given.toList()
        if (tracks.isEmpty()) return
        originalOrder = tracks
        synced = false
        newQueue()
        _state.update { it.copy(queue = tracks, index = index.coerceIn(0, tracks.lastIndex), shuffle = false, smartShuffle = false, smartPicks = emptySet(), queueTitle = title, error = null) }
        loadCurrent(startMs.coerceAtLeast(0), playWhenReady)
    }

    // a radio still being fetched for the old queue would land in (and skip through) the new one
    private fun newQueue() {
        radioJob?.cancel()
        failStreak = 0
    }

    /** True while the current track's stream is still being resolved (engine still holds no / the previous media). */
    val isLoading: Boolean get() = loadingKey != null
    val isLoaded: Boolean get() = loadedKey != null && loadedKey == _state.value.current?.key

    // switched to another service mid-song: already in the history under its first copy (just the first load)
    private var noRecord: String? = null
    // the song whose play was last counted (or skipped as already counted)
    private var recordedKey: String? = null

    private fun record(track: Track) {
        if (noRecord != track.key) library.recordPlay(track)
        recordedKey = track.key
    }

    enum class Switch { DONE, NOT_FOUND, PREVIEW_ONLY }

    /** Plays the current song from [target] instead, at the same spot, if [target] has a sure match it can play in full. */
    suspend fun switchSource(target: Source): Switch {
        val cur = _state.value.current ?: return Switch.NOT_FOUND
        if (cur.source == target) return Switch.DONE
        if (synced) return Switch.NOT_FOUND
        val match = matcher.find(target, cur)?.takeIf { it.source == target } ?: return Switch.NOT_FOUND
        // a 30 s preview started from the old spot would just end: full songs only
        if (providers[target] is app.nocturne.source.PreviewCatalog || app.nocturne.source.Previews.isPreview(match)) {
            val stream = try {
                resolve(match)
            } catch (e: kotlinx.coroutines.CancellationException) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                null
            } catch (e: Exception) {
                null
            } ?: return Switch.NOT_FOUND
            if (stream.preview) return Switch.PREVIEW_ONLY
        }
        replaceCurrent(cur, match)
        return Switch.DONE
    }

    private fun replaceCurrent(old: Track, new: Track) {
        val s = _state.value
        if (s.current?.key != old.key) return
        val loading = loadingKey != null
        val pos = when {
            loading -> pendingStartMs ?: s.positionMs
            loadedKey == old.key && !outside -> engine.positionMs
            else -> s.positionMs
        }.let { p -> if (new.durationMs > 0) p.coerceAtMost(new.durationMs - 1000).coerceAtLeast(0) else p }
        val play = if (loading) pendingPlay ?: !userPaused else s.isPlaying
        _state.update { st ->
            if (st.current?.key != old.key) return@update st
            // the new copy may already sit further on in the queue: keep only this one
            val q = st.queue.mapIndexedNotNull { i, t -> if (i == st.index) new else t.takeIf { it.key != new.key } }
            st.copy(queue = q, index = q.indexOf(new).coerceAtLeast(0), smartPicks = if (old.key in st.smartPicks) st.smartPicks - old.key + new.key else st.smartPicks)
        }
        originalOrder = originalOrder.filter { it.key != new.key }.map { if (it.key == old.key) new else it }
        // still loading (or loaded paused): nothing was counted yet, so the new copy counts
        val counted = recordedKey == old.key
        noRecord = new.key.takeIf { counted }
        if (counted) recordedKey = new.key
        loadCurrent(pos, play)
    }

    fun startRadio(track: Track) {
        play(listOf(track), title = app.nocturne.i18n.t("Radio • %s", track.title))
        fetchRadio(track, replace = true)
    }

    /** Keeps what already played and the current song, swaps everything after it for [tracks]; plays them if nothing is on. */
    fun replaceUpcoming(tracks: List<Track>, title: String? = null) {
        if (synced) return
        val cur = _state.value.current ?: return play(tracks, 0, title)
        val heard = _state.value.queue.take(_state.value.index + 1).mapTo(HashSet()) { it.key }
        val add = filterExplicit(tracks).filter { it.key !in heard }.distinctBy { it.key }
        if (add.isEmpty()) return
        radioJob?.cancel()
        _state.update { s -> s.copy(queue = s.queue.take(s.index + 1) + add, shuffle = false, smartShuffle = false, smartPicks = emptySet(), queueTitle = title ?: s.queueTitle) }
        originalOrder = _state.value.queue
        queueChanged()
    }

    /** Inserts right after the current track (moving copies already queued); starts playback on an empty queue. False if nothing changed. */
    fun playNext(tracks: List<Track>): Boolean = enqueue(tracks, next = true)

    /** Appends to the end of the queue (moving copies already queued); starts playback on an empty queue. */
    fun addToQueue(tracks: List<Track>): Boolean = enqueue(tracks, next = false)

    private fun enqueue(tracks: List<Track>, next: Boolean): Boolean {
        val add = filterExplicit(tracks).distinctBy { it.key }
        if (add.isEmpty()) return false
        val cur = _state.value.current
        if (cur == null) { play(add); return true }
        val fresh = add.filter { it.key != cur.key }
        if (fresh.isEmpty()) return false
        val keys = fresh.map { it.key }.toSet()
        _state.update { s ->
            val c = s.current ?: return@update s
            val kept = s.queue.filterIndexed { i, t -> i == s.index || t.key !in keys }
            val idx = kept.indexOfFirst { it === c }.takeIf { it >= 0 } ?: kept.indexOfFirst { it.key == c.key }.coerceAtLeast(0)
            // shuffled: songs added at the end get spread out too
            val added = if (!next && s.shuffle && smarter) Shuffle.spread(fresh, after = kept.lastOrNull(), recent = recentKeys()) else fresh
            val q = kept.toMutableList().apply { if (next) addAll(idx + 1, added) else addAll(added) }
            s.copy(queue = q, index = idx)
        }
        // keep the un-shuffled order in step so turning shuffle off doesn't lose the placement
        if (_state.value.shuffle) {
            val base = originalOrder.filter { it.key !in keys }.toMutableList()
            val at = base.indexOfFirst { it.key == cur.key }
            if (next && at >= 0) base.addAll(at + 1, fresh) else base.addAll(fresh)
            originalOrder = base
        }
        queueChanged()
        return true
    }

    /** Removes the queue entry at [i] (re-located by key if the queue moved meanwhile); skips ahead when it's the current track. */
    fun removeFromQueue(i: Int, track: Track) {
        val s = _state.value
        val at = if (s.queue.getOrNull(i)?.key == track.key) i else s.queue.indexOfFirst { it.key == track.key }
        if (at < 0) return
        if (at != s.index) return removeAt(at)
        when {
            s.queue.size == 1 -> stop()
            at < s.queue.lastIndex -> {
                _state.update { it.copy(queue = it.queue.toMutableList().apply { removeAt(at) }) }
                loadCurrent(0, s.isPlaying || loadingKey != null)
            }
            else -> {
                _state.update { it.copy(queue = it.queue.toMutableList().apply { removeAt(at) }, index = at - 1) }
                pause()
                loadCurrent(0, false)
            }
        }
    }

    fun removeAt(i: Int) {
        val s = _state.value
        if (i == s.index || i !in s.queue.indices) return
        _state.update { it.copy(queue = it.queue.toMutableList().apply { removeAt(i) }, index = if (i < it.index) it.index - 1 else it.index) }
        queueChanged()
    }

    fun move(from: Int, to: Int) {
        _state.update { s ->
            if (from !in s.queue.indices || to !in s.queue.indices) return@update s
            val q = s.queue.toMutableList()
            val t = q.removeAt(from)
            q.add(to, t)
            val cur = s.current
            // the same copy, not an earlier duplicate of it
            s.copy(queue = q, index = q.indexOfFirst { it === cur }.takeIf { it >= 0 } ?: q.indexOfFirst { it.key == cur?.key })
        }
        queueChanged()
    }

    fun clearQueue() {
        val cur = _state.value.current ?: return
        _state.update { it.copy(queue = listOf(cur), index = 0) }
        queueChanged()
    }

    fun skipTo(i: Int) {
        if (i !in _state.value.queue.indices) return
        _state.update { it.copy(index = i) }
        loadCurrent(0, true)
    }

    fun toggle() = if (_state.value.isPlaying) pause() else resume()

    private var btAt = 0L
    private var btOn = false

    private fun btDelayMs(): Int {
        val now = nowMillis()
        if (now - btAt > 2000) { btAt = now; btOn = app.nocturne.bluetoothOutput() }
        return if (btOn) settings.value.bluetoothDelayMs else 0
    }

    /** [pos] as it reaches the ear: minus what is still in the output buffer and the Bluetooth link, plus the user's own offset. */
    fun heardMs(pos: Long): Long = pos - engine.outputLatencyMs - btDelayMs() + settings.value.lyricsOffsetMs

    /** Where a video should be so the picture matches the sound in the headphones. */
    fun videoMs(pos: Long): Long = (pos - engine.outputLatencyMs - btDelayMs()).coerceAtLeast(0)

    var remote: RemoteOutput? = null
        set(v) {
            field = v
            if (v != null) { stopExternal(); loadJob?.cancel(); loadingKey = null; overlap = null; armedKey = null; engine.stop(); loadedKey = null }
            _state.update { it.copy(remoteName = v?.name, isBuffering = false) }
        }

    /** Remote device's playback mirrored into the local state (no audio here). */
    fun mirror(track: Track?, positionMs: Long, durationMs: Long, playing: Boolean) {
        if (remote == null) return
        _state.update { s ->
            val base = when {
                track == null -> s
                s.current?.key == track.key -> s
                else -> s.queue.indexOfFirst { it.key == track.key }.let { i -> if (i >= 0) s.copy(index = i) else s.copy(queue = listOf(track), index = 0) }
            }
            base.copy(positionMs = positionMs, durationMs = durationMs.takeIf { it > 0 } ?: base.current?.durationMs ?: 0, isPlaying = playing, isBuffering = false)
        }
    }

    fun resume() {
        val s = _state.value
        val cur = s.current ?: return
        remote?.let { r ->
            if (loadedKey != cur.key) loadCurrent(s.positionMs, true) else r.send("play")
            _state.update { it.copy(isPlaying = true) }
            return
        }
        ext?.let { e -> extSend(e, "play"); _state.update { it.copy(isPlaying = true) }; return }
        // While loading, the engine still holds the previous media: play() would restart the old track.
        // flip the button right away; the engine's own event confirms (or corrects) it
        _state.update { it.copy(isPlaying = true) }
        userPaused = false
        preloaded = null
        if (loadingKey != null) { pendingPlay = true; return }
        // play on a song that already ran out: go on (or start it over at the end of the queue)
        val d = engine.durationMs
        if (loadedKey == cur.key && d > 5000 && engine.positionMs >= d - 1000) {
            if (s.repeat == RepeatMode.OFF && s.index >= s.queue.lastIndex) loadCurrent(0, true) else advanceAfterEnd()
            return
        }
        if (loadedKey != cur.key || engine.durationMs <= 0 && !s.isBuffering) loadCurrent(s.positionMs, true) else engine.play()
    }

    fun pause() {
        remote?.let { it.send("pause"); _state.update { s -> s.copy(isPlaying = false) }; return }
        ext?.let { e -> extSend(e, "pause"); _state.update { s -> s.copy(isPlaying = false) }; return }
        _state.update { it.copy(isPlaying = false, positionMs = runCatching { engine.positionMs }.getOrDefault(it.positionMs).takeIf { p -> p > 0 } ?: it.positionMs) }
        userPaused = true
        if (loadingKey != null) pendingPlay = false
        overlap = null
        engine.pause()
    }

    fun next() {
        val s = _state.value
        when {
            s.index < s.queue.lastIndex -> { _state.update { it.copy(index = it.index + 1) }; loadCurrent(0, true) }
            s.repeat == RepeatMode.ALL && s.queue.isNotEmpty() -> { _state.update { it.copy(index = 0) }; loadCurrent(0, true) }
            else -> s.current?.let { if (settings.value.autoplayRadio && !synced) fetchRadio(it, replace = false, advance = true) }
        }
    }

    fun previous() {
        val s = _state.value
        if (currentPos() > 3000 || s.index <= 0) seekTo(0)
        else { _state.update { it.copy(index = it.index - 1) }; loadCurrent(0, true) }
    }

    // the engine still holds the previous song while this one loads (or none at all after a restore)
    private fun currentPos(): Long = if (outside || !isLoaded || loadingKey != null) _state.value.positionMs else engine.positionMs

    fun seekTo(ms: Long) {
        endedGen = -1 // played to the end again after a seek back: that end counts too
        remote?.let { it.send("seek", ms); _state.update { s -> s.copy(positionMs = ms) }; return }
        ext?.let { e -> extSend(e, "seek", ms); _state.update { s -> s.copy(positionMs = ms) }; return }
        if (loadingKey != null) pendingStartMs = ms else engine.seekTo(ms)
        _state.update { it.copy(positionMs = ms) }
    }

    fun seekBy(deltaMs: Long) {
        val st = _state.value
        val pos = currentPos()
        val dur = if (outside || !isLoaded) st.durationMs else engine.durationMs
        seekTo((pos + deltaMs).coerceIn(0, dur.coerceAtLeast(0)))
    }

    private var smartJob: kotlinx.coroutines.Job? = null

    /** off -> shuffle -> smart shuffle -> off. */
    fun toggleShuffle() {
        val s0 = _state.value
        if (s0.shuffle && !s0.smartShuffle && s0.current != null && s0.queue.size > 1) { startSmartShuffle(); return }
        if (s0.smartShuffle) {
            smartJob?.cancel()
            _state.update { s ->
                val picks = s.smartPicks
                val cur = s.current
                val q = s.queue.filterIndexed { i, t -> i == s.index || t.key !in picks }
                s.copy(queue = q, index = cur?.let { c -> q.indexOfFirst { it.key == c.key } }?.coerceAtLeast(0) ?: 0, smartShuffle = false, smartPicks = emptySet())
            }
        }
        _state.update { s ->
            val cur = s.current ?: return@update s.copy(shuffle = !s.shuffle)
            if (!s.shuffle) {
                originalOrder = s.queue
                val q = if (smarter) Shuffle.startingWith(s.queue, s.index, recent = recentKeys())
                else listOf(cur) + s.queue.filterIndexed { i, _ -> i != s.index }.shuffled()
                s.copy(shuffle = true, queue = q, index = 0)
            } else {
                val inQueue = s.queue.mapTo(HashSet()) { it.key }
                val inOriginal = originalOrder.mapTo(HashSet()) { it.key }
                val base = originalOrder.filter { it.key in inQueue } + s.queue.filter { it.key !in inOriginal }
                s.copy(shuffle = false, queue = base, index = base.indexOfFirst { it.key == cur.key }.coerceAtLeast(0))
            }
        }
        queueChanged()
    }

    // Like Spotify: shuffle the queue and slip in a fitting recommendation after every few songs.
    private fun startSmartShuffle() {
        _state.update { it.copy(smartShuffle = true) }
        queueChanged()
        smartJob?.cancel()
        smartJob = scope.launch {
            val st = _state.value
            val have = st.queue.map { it.key }.toSet()
            val smart = smarter
            val liked = if (smart) library.state.value.liked else emptyList()
            val seeds = if (smart) smartSeeds(st.queue, liked) else st.queue.shuffled().take(6)
            val found = withContext(Dispatchers.Default) {
                seeds.map { seed -> async { runCatching { providers[seed.source]?.related(seed).orEmpty() }.getOrDefault(emptyList()).filter { settings.value.suggests(it.source) } } }.awaitAll()
            }
            val picks = if (smart) Shuffle.rankPicks(found, liked, st.queue, have, recentKeys(), library::isBlocked)
            else {
                // round-robin across seeds so one artist doesn't take over
                val picks = mutableListOf<Track>()
                val seen = have.toMutableSet()
                val max = found.maxOfOrNull { it.size } ?: 0
                for (i in 0 until max) for (l in found) l.getOrNull(i)?.let { t -> if (seen.add(t.key) && !library.isBlocked(t)) picks += t }
                picks
            }
            if (picks.isEmpty()) return@launch
            _state.update { s ->
                if (!s.smartShuffle) return@update s
                val out = s.queue.take(s.index + 1).toMutableList()
                val rest = s.queue.drop(s.index + 1)
                if (smart) {
                    val (mixed, used) = Shuffle.mixIn(rest, picks.filter { p -> s.queue.none { it.key == p.key } }, before = s.current)
                    return@update s.copy(queue = out + mixed, smartPicks = used.map { it.key }.toSet())
                }
                var p = 0
                rest.forEachIndexed { i, t ->
                    out += t
                    if (i % 3 == 2 && p < picks.size) out += picks[p++]
                }
                while (p < picks.size && p < 3 + rest.size / 3) out += picks[p++]
                s.copy(queue = out, smartPicks = picks.take(p).map { it.key }.toSet())
            }
            queueChanged()
        }
    }

    private val smarter: Boolean get() = settings.value.has(Feature.SMART_SHUFFLE)

    // songs heard lately, kept towards the end of a shuffle
    private fun recentKeys(): Set<String> = library.state.value.history.take(30).mapTo(HashSet()) { it.track.key }

    // a few songs from the queue plus liked songs, preferring liked ones by artists in the queue
    private fun smartSeeds(queue: List<Track>, liked: List<Track>): List<Track> {
        val fromQueue = queue.shuffled().take(4)
        val artists = queue.mapTo(HashSet(), Shuffle::artistOf)
        val keys = queue.mapTo(HashSet()) { it.key }
        val (close, other) = liked.filter { it.key !in keys && !library.isBlocked(it) }.partition { Shuffle.artistOf(it) in artists }
        val fromLikes = (close.shuffled().take(2) + other.shuffled()).take(6 - fromQueue.size)
        return fromQueue + fromLikes
    }

    fun setRepeat(mode: RepeatMode) {
        if (_state.value.repeat == mode) return
        _state.update { it.copy(repeat = mode) }
        queueChanged()
    }

    fun cycleRepeat() {
        _state.update { it.copy(repeat = RepeatMode.entries[(it.repeat.ordinal + 1) % RepeatMode.entries.size]) }
        queueChanged()
    }

    private var wakeAt = 0L

    /** Alarm: resumes the queue (or starts the user's music) and fades it in. */
    fun wake(fallback: List<Track>) {
        wakeAt = nowMillis()
        val s = _state.value
        when {
            s.isPlaying -> Unit
            s.current != null -> resume()
            fallback.isNotEmpty() -> play(fallback.shuffled(), 0, app.nocturne.i18n.t("Wake-up alarm"))
        }
    }

    fun setVolume(v: Float) {
        remote?.let { it.send("vol", vol = v); return }
        ext?.let { e -> extSend(e, "vol", vol = v) }
        engine.setVolume(v)
        settings.update { it.copy(volume = v) }
    }

    val audioFx: Set<AudioFx> get() = engine.fx

    /** Spectrum for the EQ icon, polled per frame; null → the UI animates a synthetic one. */
    fun levels(): FloatArray? = engine.levels()
    fun spectrum(bands: Int): FloatArray? = engine.spectrum(bands)

    /** Live EQ while dragging, without persisting settings. */
    fun previewEqualizer(gains: List<Float>) { if (partyAudio == null) engine.setEqualizer(true, gains) }

    /** Listen-together guest: the host's version / EQ / effects replace ours until set back to null. */
    var partyAudio: app.nocturne.party.PartyAudio? = null
        set(v) {
            if (field == v) return
            field = v
            applyAudioSettings()
        }

    fun applyAudioSettings() {
        val s = settings.value
        val a = partyAudio
        engine.setSkipSilence(s.skipSilence)
        val podcast = _state.value.current?.isPodcast == true
        val speed = a?.speed ?: if (podcast) s.podcastSpeed else s.playbackSpeed
        // plain speed keeps the notes when asked; versions keep their pitch shift
        val version = !podcast && (if (a != null) a.version ?: TrackVersion.isVersion(speed, a.reverb) else TrackVersion.playsAsVersion(speed, s.reverb, s.versionSpeed))
        rampSpeed(speed, s.has(Feature.KEEP_PITCH) && !version)
        _state.update { it.copy(speed = speed) }
        if (a != null) engine.setEqualizer(a.eq, a.gains.takeIf { it.size == Eq.bands.size } ?: List(Eq.bands.size) { 0f })
        else engine.setEqualizer(s.eqEnabled, s.eqGains)
        applyEffects()
        DspControl.reverb = a?.reverb ?: s.reverb
        val want = vocalWanted()
        if (want != lastVocal) { lastVocal = want; swapVocal(want) }
    }

    // An instrumental is already vocal-free: the DSP remover stays off for it.
    private fun applyEffects() {
        val s = settings.value
        val a = partyAudio
        val vocal = vocalWanted() && !_state.value.instrumental
        if (a != null) engine.setEffects(a.normalize, a.spatial, a.eightD, vocal)
        else engine.setEffects(s.normalizeVolume, s.spatialAudio, s.eightD, vocal)
    }

    private fun vocalWanted() = partyAudio?.vocal ?: settings.value.vocalRemover

    // Vocal remover toggled mid-track: switch between the original and its instrumental at the same position.
    private fun swapVocal(on: Boolean) {
        swapJob?.cancel()
        val cur = _state.value.current ?: return
        if (loadingKey != null || loadedKey != cur.key) return // the pending load reads the setting itself
        if (on == _state.value.instrumental) return
        swapJob = scope.launch {
            val src = if (on) instrumentals.find(cur) ?: return@launch else cur
            val stream = runCatching { resolve(src) }.getOrNull()?.forAudio(src, cur) ?: return@launch
            if (_state.value.current?.key != cur.key || loadingKey != null || vocalWanted() != on) return@launch
            val pos = engine.positionMs
            overlap = null
            armedKey = null
            engine.load(stream, cur, pos, _state.value.isPlaying)
            audioTrack = src
            setInstrumental(on)
        }
    }

    private fun setInstrumental(on: Boolean) {
        val was = _state.value.instrumental
        _state.update { it.copy(instrumental = on) }
        applyEffects()
        // shown as a subtitle in the player, no toast
    }

    private var speedJob: Job? = null
    private var appliedSpeed = Float.NaN
    private var appliedKeep: Boolean? = null

    // Version / speed changes glide (ease-in-out, ~1.3 s) while playing instead of jumping.
    // Keep pitch only flips at 1x, where both modes sound the same: a glide from Nightcore to a plain
    // speed goes home first, then on. Back at 1x the mode stays.
    private fun rampSpeed(target: Float, keep: Boolean) {
        val want = if (target == 1f) appliedKeep else keep
        if (appliedSpeed == target && want == appliedKeep) return
        speedJob?.cancel()
        fun setKeep(k: Boolean?) { if (k != null && k != appliedKeep) { appliedKeep = k; engine.setKeepPitch(k) } }
        if (appliedSpeed.isNaN() || !_state.value.isPlaying) {
            setKeep(want)
            appliedSpeed = target
            engine.setPlaybackSpeed(target)
            return
        }
        speedJob = scope.launch {
            if (want != null && want != appliedKeep) {
                // never set yet: everything so far ran at 1x
                if (appliedKeep != null) glide(1f)
                setKeep(want)
            }
            glide(target)
        }
    }

    private suspend fun glide(target: Float) {
        val from = appliedSpeed
        if (from == target) return
        // the music glides to the new speed: longer for bigger jumps
        val span = (900 + kotlin.math.abs(target - from) * 1600).toLong().coerceAtMost(2500)
        val steps = (span / 40).toInt().coerceAtLeast(10)
        for (i in 1..steps) {
            delay(span / steps)
            val t = i / steps.toFloat()
            appliedSpeed = if (i == steps) target else from + (target - from) * t * t * (3 - 2 * t)
            engine.setPlaybackSpeed(appliedSpeed)
        }
    }

    fun setSleepTimer(minutes: Int?) {
        _state.update { it.copy(sleepAtMs = minutes?.let { m -> nowMillis() + m * 60_000L }, sleepAfterTrack = false) }
    }

    fun sleepAfterCurrentTrack() = _state.update { it.copy(sleepAtMs = null, sleepAfterTrack = true) }

    private fun curate(candidates: List<Track>): List<Track> {
        val queueKeys = _state.value.queue.map { it.key }.toSet()
        val recent = library.state.value.history.take(25).map { it.track.key }.toSet()
        val musical = filterExplicit(candidates)
            .filter { it.key !in queueKeys && !library.isBlocked(it) && settings.value.suggests(it.source) }
            .filter { it.durationMs == 0L || it.durationMs in 45_000L..15 * 60_000L }
        val pool = musical.filter { it.key !in recent }.takeIf { it.size >= 5 } ?: musical
        val favorites = library.favoriteArtists()
        val perArtist = mutableMapOf<String, Int>()
        val picked = mutableListOf<Track>()
        val deferred = mutableListOf<Track>()
        for (t in pool) {
            val artist = t.artists.firstOrNull()?.name?.lowercase().orEmpty()
            val count = perArtist[artist] ?: 0
            val lastSame = picked.lastOrNull()?.artists?.firstOrNull()?.name?.lowercase() == artist
            val cap = if (artist in favorites) 4 else 3
            if (artist.isNotEmpty() && (count >= cap || lastSame)) deferred += t
            else {
                picked += t
                perArtist[artist] = count + 1
            }
        }
        return picked + deferred.filter { (perArtist[it.artists.firstOrNull()?.name?.lowercase().orEmpty()] ?: 0) < 5 }
    }

    // every copy goes; if it was playing, the next other song takes over
    fun dropTrack(track: Track) {
        val s = _state.value
        if (s.queue.none { it.key == track.key }) return
        val q = s.queue.filter { it.key != track.key }
        if (s.current?.key != track.key) {
            val cur = s.current
            _state.update { it.copy(queue = q, index = q.indexOfFirst { t -> t === cur }.takeIf { i -> i >= 0 } ?: q.indexOfFirst { t -> t.key == cur?.key }.coerceAtLeast(0)) }
            return
        }
        if (q.isEmpty()) { stop(); return }
        val after = s.queue.drop(s.index + 1).firstOrNull { it.key != track.key }
        val idx = after?.let { a -> q.indexOfFirst { it === a } } ?: if (s.repeat == RepeatMode.ALL) 0 else -1
        if (idx >= 0) {
            _state.update { it.copy(queue = q, index = idx) }
            loadCurrent(0, true)
        } else {
            _state.update { it.copy(queue = q, index = q.lastIndex) }
            loadCurrent(0, false)
            ensureAutoplay()
        }
    }

    fun ensureAutoplay() {
        val s = _state.value
        val cur = s.current ?: return
        if (!synced && s.index >= s.queue.lastIndex - 1) fetchRadio(cur, replace = false)
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    // optimistic: the state changes at once, the other app's reports catch up (see ExternalClock)
    private fun extSend(e: ExternalPlayer, op: String, ms: Long = 0, vol: Float = -1f) {
        val key = extKey
        val now = nowMillis()
        when (op) {
            // not heard of there yet (loaded paused): the clock waits for the first report
            "play" -> { extSince = now; extClock.play(now, hold = !extHeard) }
            "pause" -> extClock.pause(now)
            "seek" -> extClock.seek(ms, now)
        }
        extPollSoon = true
        if (op == "play") extBusy++
        scope.launch(start = kotlinx.coroutines.CoroutineStart.ATOMIC) {
            try {
                runCatching { e.command(op, ms, vol) }.onFailure { x ->
                    if (x.isCancellation()) return@onFailure
                    if (op != "vol") x.userMessage()?.let { m -> if (m != extNoticed) { extNoticed = m; notify(m) } }
                    if (op == "play" && key != null && key == extKey) playHere()
                }
            } finally {
                if (op == "play") extBusy--
            }
        }
    }

    // the other app is gone: carry on with the same song here, from where it was
    private fun playHere() {
        val key = extKey ?: return
        val pos = _state.value.positionMs
        stopExternal()
        extSkip = key
        extSkipAt = nowMillis()
        loadCurrent(pos, true)
    }

    private fun stopExternal() {
        val e = external
        extJob?.cancel()
        handoff = null
        if (extKey != null && e != null) scope.launch { runCatching { e.command("pause") } }
        extKey = null
        _state.update { it.copy(externalName = null) }
    }

    // mirrors the other app's playback: its next song moves Nocturne's queue, the end of the run plays on here
    private fun watchExternal(ex: ExternalPlayer, first: Track, run: List<String>) {
        extJob?.cancel()
        extJob = scope.launch {
            var track = first
            var since = nowMillis()
            var last: ExternalState? = null
            // when the reports stopped coming: an outage is judged in time, however slowly we ask
            var failSince = 0L
            // where the other app is in the run it was given, and a song put into its own queue to come next
            var runAt = run.indexOf(first.id)
            var queued: String? = null
            var queueTried: String? = null
            // tried, maybe landed (timed out): seeing it come on isn't "something else"
            var triedId: String? = null
            var queueJob: Job? = null
            var prepJob: Job? = null
            var checkedEnd: String? = null
            var nextPoll = 0L
            var wasFg = app.nocturne.AppForeground.visible.value
            // a slow start must not look like "something else plays there"
            val grace = ex.startWaitMs + 1500
            while (isActive && extKey == track.key) {
                val fg = app.nocturne.AppForeground.visible.value
                // back on screen: the real state at once
                if (fg && !wasFg) nextPoll = 0
                wasFg = fg
                if (extPollSoon) { extPollSoon = false; nextPoll = minOf(nextPoll, nowMillis() + 1200) }
                val tick = if (fg) 500L else 1000L
                if (nowMillis() >= nextPoll) {
                    var wait = 0L
                    val st = try { ex.poll() } catch (e: ExternalBusy) { wait = e.retryInMs; null }
                        catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
                    val at = nowMillis()
                    val starting = extBusy > 0
                    when {
                        wait > 0 -> failSince = 0 // asked to slow down: still there
                        st == null -> {
                            if (failSince == 0L) failSince = at
                            if (!starting && _state.value.isPlaying && at - failSince >= OUTAGE_MS) { playHere(); return@launch }
                        }
                        else -> failSince = 0
                    }
                    // while a start or play is on its way, only the song itself coming on counts
                    val fromBefore = starting && !(st?.trackId == track.id && st?.playing == true)
                    if (st != null && !fromBefore) {
                        if (st.live && st.trackId == track.id) extHeard = true
                        val nearEnd = last?.let { it.trackId == track.id && it.durationMs - it.positionMs < 5000 } == true
                        if (st.trackId == track.id) {
                            extClock.report(st, at)
                            if (!st.playing && last?.playing == true && st.positionMs < 1000 && nearEnd) { onEnded(); return@launch }
                        } else if (st.trackId != null && (st.trackId in run || st.trackId == queued || st.trackId == triedId)) {
                            val q = _state.value
                            val nextOne = q.queue.getOrNull(q.index + 1)
                            if (nextOne != null && nextOne.id == st.trackId && nextOne.source == track.source) {
                                if (st.trackId == queued || st.trackId == triedId) { queued = null; triedId = null } else runAt = run.indexOf(st.trackId)
                                track = nextOne
                                extKey = track.key
                                loadedKey = track.key
                                extHeard = true
                                since = at
                                // a song readied here for a handover that didn't come
                                if (handoff != null) { handoff = null; engine.stop() }
                                extClock.reset(track.id, st.positionMs, st.durationMs.takeIf { it > 0 } ?: track.durationMs, st.playing, at)
                                _state.update { it.copy(index = q.index + 1, positionMs = st.positionMs, durationMs = track.durationMs, isPlaying = st.playing) }
                                record(track)
                                queueChanged()
                            } else { next(); return@launch } // the queue changed meanwhile: start what Nocturne has next
                        } else if (at - maxOf(since, extSince) > grace) {
                            if (nearEnd) { onEnded(); return@launch }
                            // something else plays there now: let it be
                            extKey = null
                            _state.update { it.copy(isPlaying = false, externalName = null) }
                            return@launch
                        }
                        last = st
                    }
                    // a report a second is plenty on screen; out of sight only the song changes matter, and paused hardly anything
                    nextPoll = at + when {
                        wait > 0 -> wait.coerceAtLeast(1000)
                        failSince > 0 || starting || fg -> 1000L
                        extClock.playing -> 3000L
                        else -> 45_000L
                    }
                }
                val now = nowMillis()
                if (extClock.trackId != track.id) { delay(tick); continue }
                val pos = extClock.position(now)
                _state.update { it.copy(positionMs = pos, durationMs = extClock.durationMs.takeIf { d -> d > 0 } ?: it.durationMs, isPlaying = extClock.playing, isBuffering = false) }
                val left = extClock.durationMs - pos
                if (extClock.playing && extClock.durationMs > 0 && extBusy == 0) {
                    // ask again just after the song should have changed
                    if (left < nextPoll - now) nextPoll = now + left + 400
                    val q = _state.value
                    val want = when {
                        q.sleepAfterTrack -> null
                        q.repeat == RepeatMode.ONE -> track
                        else -> followerOf(q)?.let { q.queue[it] }
                    }
                    val upcoming = queued ?: run.getOrNull(runAt + 1)
                    val wantThere = want != null && want.id != track.id && want.source == track.source && ex.handles(want)
                    // a song that plays here next: open it a few seconds early so it starts without a gap
                    if (want != null && want.key != track.key && !ex.handles(want) && left <= HANDOFF_PREP_MS && handoff != want.key && prepJob?.isActive != true) {
                        prepJob = prepareHandoff(want, track.key)
                    }
                    if (!(wantThere && want?.id == upcoming)) {
                        if (wantThere && queued == null && queueTried != want?.key && left in ENQUEUE_LATEST..ENQUEUE_EARLIEST) {
                            // the queue changed under the run: slip the right song into the other app's own queue, late,
                            // so a skip before the end leaves as little behind there as possible
                            val w = want!!
                            val key = track.key
                            queueTried = w.key
                            triedId = w.id
                            // on its own: a slow answer mustn't hold up the clock
                            queueJob = scope.launch {
                                val ok = withTimeoutOrNull(ENQUEUE_TIMEOUT_MS) { runCatching { ex.enqueue(w) }.getOrDefault(false) } == true
                                if (ok && extKey == key) queued = w.id
                            }
                        } else if (left <= tick + 300 && queueJob?.isActive != true) {
                            // ask once more before handing over: the clock may have drifted from the other app
                            if (checkedEnd != track.key) {
                                checkedEnd = track.key
                                val st = runCatching { ex.poll() }.getOrNull()
                                if (st != null && st.trackId != track.id) { nextPoll = 0; continue }
                                if (st != null) {
                                    val at = nowMillis()
                                    extClock.report(st, at)
                                    if (extClock.durationMs - extClock.position(at) > tick + 1000) { delay(tick); continue }
                                }
                            }
                            // it would go on with something Nocturne doesn't have next: hand over right at the end
                            delay((extClock.durationMs - extClock.position(nowMillis())).coerceAtLeast(0))
                            if (extKey != track.key) return@launch
                            if (upcoming != null && !wantThere && (want == null || !ex.handles(want))) {
                                scope.launch { runCatching { ex.command("pause") } }
                                if (want == null) _state.update { it.copy(isPlaying = false) }
                            }
                            if (want != null && handOver(want)) return@launch
                            onEnded()
                            return@launch
                        }
                    }
                }
                delay(tick)
            }
        }
    }

    // the song after the other app's one: resolved and opened paused here, so the handover only has to press play
    private fun prepareHandoff(next: Track, forKey: String): Job = scope.launch {
        val stream = runCatching { resolve(next) }.getOrNull() ?: return@launch
        val s = _state.value
        if (extKey != forKey || s.current?.key != forKey || remote != null || synced || vocalWanted()) return@launch
        if (followerOf(s)?.let { s.queue[it].key } != next.key) return@launch
        handoff = next.key
        engine.preload(stream, next, 0)
    }

    // the other app's song ended and the next one is already open here: it just starts
    private fun handOver(next: Track): Boolean {
        if (handoff != next.key) return false
        val s = _state.value
        val to = followerOf(s) ?: return false
        if (s.queue[to].key != next.key) return false
        handoff = null
        extKey = null
        // the other app is done here: it mustn't run on into its own picks
        external?.let { e -> scope.launch { runCatching { e.command("pause") } } }
        _state.update { it.copy(externalName = null, isPlaying = true) }
        tookOver(s, to, next)
        engine.play()
        prefetchNext()
        return true
    }

    // Reuses the error snackbar for short notices.
    fun showMessage(msg: String) = _state.update { it.copy(error = msg) }

    fun stop() {
        stopExternal()
        radioJob?.cancel()
        loadJob?.cancel()
        loadingKey = null
        loadedKey = null
        preloaded = null
        overlap = null
        armedKey = null
        engine.stop()
        _state.update { PlayerState(shuffle = it.shuffle, repeat = it.repeat) }
        saveJob?.cancel()
        FileStore.delete(QUEUE_FILE)
    }

    private fun filterExplicit(tracks: List<Track>) =
        if (settings.value.hideExplicit) tracks.filterNot { it.explicit } else tracks

    // one radio fetch: what it queued, and the other services' picks still waiting for room between its own songs
    private class RadioRun(val seed: Track) {
        val mine = HashSet<String>()
        var own = 0
        var fellBack = false
        val waiting = linkedMapOf<Source, MutableList<Track>>()
        // Next was pressed on this song at the end of the queue: go on once something lands
        var advanceFrom: String? = null
        // asked again from a later song while this one was still busy
        var again = false
    }
    private var radioRun: RadioRun? = null

    private fun fetchRadio(seed: Track, replace: Boolean, advance: Boolean = false) {
        // one already on its way for this queue still helps: let it finish instead of starting over
        val live = radioRun?.takeIf { radioJob?.isActive == true }
        if (live != null && !replace) {
            if (advance) live.advanceFrom = _state.value.current?.key
            if (seed.key != live.seed.key) live.again = true
            return
        }
        radioJob?.cancel()
        val run = RadioRun(seed)
        if (advance) run.advanceFrom = seed.key
        radioRun = run
        radioJob = scope.launch {
            val parts = Channel<RadioPart>(Channel.UNLIMITED)
            launch(Dispatchers.Default) {
                try {
                    radioGather.gather(seed) { parts.send(it) }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // nothing more then
                } finally {
                    parts.close()
                }
            }
            for (part in parts) addRadio(run, part)
            if (radioRun !== run) return@launch
            radioRun = null
            radioJob = null
            // the queue ran short again meanwhile: go on from where it is now
            val s = _state.value
            if (run.again && settings.value.autoplayRadio && !synced && s.repeat == RepeatMode.OFF && s.index >= s.queue.lastIndex - 1) s.current?.let { fetchRadio(it, replace = false) }
        }
    }

    private fun addRadio(run: RadioRun, part: RadioPart) {
        val src = run.seed.source
        val before = _state.value.queue
        val inQueue = before.mapTo(HashSet()) { RadioMix.songKey(it) }
        fun fresh(l: List<Track>) = curate(l).filter { RadioMix.songKey(it) !in inQueue }.distinctBy { RadioMix.songKey(it) }
        val own = fresh(part.own).take((MAX_RADIO - run.own).coerceAtLeast(0))
        part.others.forEach { (s, l) -> run.waiting.getOrPut(s) { mutableListOf() } += fresh(l) }
        var add = own
        // the seed's service had nothing at all: better something than an empty radio
        if (part.fallback.isNotEmpty() && run.own == 0 && own.isEmpty() && !run.fellBack) {
            run.fellBack = true
            add = fresh(part.fallback).take(MAX_RADIO)
        }
        if (add.isNotEmpty()) {
            _state.update { st -> st.copy(queue = st.queue + add) }
            run.own += own.size
            add.forEach { run.mine += it.key }
        }
        // the other services go in between the seed's songs that are still to come
        if (run.own > 0 && run.waiting.values.any { it.isNotEmpty() }) {
            val st = _state.value
            val head = st.queue.take(st.index + 1)
            val (tail, placed) = RadioMix.spread(src, st.queue.drop(st.index + 1), run.waiting, exclude = head.mapTo(HashSet()) { RadioMix.songKey(it) })
            if (placed.isNotEmpty()) {
                val keys = placed.mapTo(HashSet()) { it.key }
                run.waiting.values.forEach { l -> l.removeAll { it.key in keys } }
                placed.forEach { run.mine += it.key }
                _state.update { it.copy(queue = head + tail) }
            }
        }
        if (_state.value.queue.size == before.size) return
        queueChanged()
        val s = _state.value
        if (run.advanceFrom != null && s.current?.key == run.advanceFrom && s.index < s.queue.lastIndex) {
            run.advanceFrom = null
            next()
        }
    }

    private fun queueChanged() {
        val s = _state.value
        engine.onQueueChanged(s.index > 0, s.hasNext || settings.value.autoplayRadio)
        save()
        // a readied song that's no longer next is dropped now, not on the next tick
        armGapless()
        // "play next", reorders and radio refills: the new next song is ready at the handoff too
        if (loadingKey == null && loadedKey != null && s.queue.getOrNull(s.index + 1) != null) prefetchNext()
    }

    // a signed link dies when it says, often well before the TTL (SoundCloud: minutes)
    private class CachedStream(val stream: ResolvedStream, val at: Long, key: String) {
        val until = StreamExpiry.validUntil(key, stream.url, at, STREAM_TTL)
        fun fresh(now: Long = nowMillis()) = now < until
    }

    @kotlinx.serialization.Serializable
    private class StreamEntry(val k: String, val u: String, val m: String? = null, val h: Boolean = false, val b: Int = 0, val c: String? = null, val at: Long, val ld: Float? = null)

    // resolved stream URLs survive restarts (they stay valid for hours), so the first song after launch skips extraction
    // capped: hover prefetch adds an entry per row, a long browse would otherwise keep thousands of URLs
    private val streamCache: MutableMap<String, CachedStream> by lazy {
        val now = nowMillis()
        runCatching {
            json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(StreamEntry.serializer()), FileStore.read(STREAM_FILE) ?: "[]")
                .map { it.k to CachedStream(ResolvedStream(it.u, it.m, it.h, it.b, it.c, it.ld), it.at, it.k) }
                .filter { it.second.fresh(now) }
                .sortedBy { it.second.at }
                .associateTo(app.nocturne.data.Lru(STREAM_MAX)) { it }
        }.getOrDefault(app.nocturne.data.Lru(STREAM_MAX))
    }
    private var streamSave: Job? = null

    private fun saveStreams() {
        streamSave?.cancel()
        streamSave = scope.launch {
            delay(1500)
            // snapshot here (the map is only touched on the main thread), encode and write off it
            val all = streamCache.entries.map { it.key to it.value }
            withContext(Dispatchers.Default) { writeStreams(all) }
        }
    }

    private fun writeStreams(all: List<Pair<String, CachedStream>>) {
        val now = nowMillis()
        val list = all.filter { it.second.fresh(now) && !it.second.stream.url.startsWith("file") && !it.second.stream.url.startsWith("/") }
            .sortedByDescending { it.second.at }.take(150)
            .map { (k, v) -> StreamEntry(k, v.stream.url, v.stream.mimeType, v.stream.isHls, v.stream.bitrate, v.stream.codec, v.at, v.stream.loudnessDb) }
        runCatching { FileStore.write(STREAM_FILE, json.encodeToString(kotlinx.serialization.builtins.ListSerializer(StreamEntry.serializer()), list)) }
    }
    private val inFlight = mutableMapOf<String, kotlinx.coroutines.Deferred<ResolvedStream>>()
    private var prefetchJob: Job? = null

    var localOverride: (Track) -> String? = { null }
    var muted = false

    suspend fun streamFor(track: Track): ResolvedStream = resolve(track, allowLocal = false)

    /** A whole file to save: the same fallbacks as playback, but no HLS and no previews. */
    // the stream cache lives on the player's thread; downloads call in from background workers
    suspend fun downloadStream(track: Track, quality: app.nocturne.model.AudioQuality, fresh: Boolean = false): ResolvedStream =
        withContext(scope.coroutineContext[kotlinx.coroutines.CoroutineDispatcher] ?: Dispatchers.Main) { downloadStreamHere(track, quality, fresh) }

    private suspend fun downloadStreamHere(track: Track, quality: app.nocturne.model.AudioQuality, fresh: Boolean): ResolvedStream {
        val got = runCatching { resolve(track, fresh = fresh, allowLocal = false, quality = quality) }
        got.getOrNull()?.takeUnless { it.isHls || it.preview }?.let { return it }
        val why = got.exceptionOrNull() ?: PreviewOnlyException()
        if (why is kotlinx.coroutines.CancellationException) throw why
        return alternate(track, why, quality) { !it.isHls && !it.preview } ?: got.getOrThrow()
    }

    private suspend fun resolve(
        track: Track,
        fresh: Boolean = false,
        allowLocal: Boolean = true,
        quality: app.nocturne.model.AudioQuality = settings.value.audioQuality,
    ): ResolvedStream {
        if (engine.fake) return ResolvedStream("demo:" + track.key)
        if (allowLocal) localOverride(track)?.let { return ResolvedStream(it) }
        val key = track.key + ":" + quality
        if (!fresh) streamCache[key]?.takeIf { it.fresh() }?.let { return it.stream }
        val pending = inFlight[key]?.takeIf { !fresh && it.isActive }
            ?: scope.async(Dispatchers.Default) {
                val provider = providers[track.source] ?: error(app.nocturne.i18n.t("%s is disabled", track.source.label))
                val got = try {
                    hedged(HEDGE_MS) { provider.stream(track, quality) }
                } catch (e: Throwable) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    alternate(track, e) ?: throw e
                }
                // only a 30 s clip (SoundCloud Go+ snippet): the full song elsewhere beats it
                if (got.preview && PlaybackFallback.fullSong(track.source)) {
                    alternate(track, PreviewOnlyException()) ?: got.also { app.nocturne.source.Previews.mark(track, true) }
                } else got
            }.also { inFlight[key] = it }
        return try {
            // previews aren't kept: their links expire and the full song may turn up next time
            pending.await().also { if (!it.preview) { streamCache[key] = CachedStream(it, nowMillis(), key); saveStreams() } }
        } finally {
            if (inFlight[key] === pending && !pending.isActive) inFlight.remove(key)
        }
    }

    // the chosen copy can't play (Go+ preview, region, age gate, removed, YouTube's bot check):
    // the same song from another enabled service, only on a confident match
    private suspend fun alternate(
        track: Track,
        error: Throwable,
        q: app.nocturne.model.AudioQuality = settings.value.audioQuality,
        ok: (ResolvedStream) -> Boolean = { !it.preview },
    ): ResolvedStream? {
        for (src in PlaybackFallback.sources(track.source, error, settings.value.enabledSources)) {
            val p = providers[src] ?: continue
            for ((title, artists) in PlaybackFallback.guesses(track)) {
                val artist = artists.firstOrNull().orEmpty()
                val want = norm(title)
                if (want.isEmpty()) continue
                val found = runCatching { p.search("$title $artist", app.nocturne.model.SearchFilter.SONGS) }.getOrNull().orEmpty()
                    .filterIsInstance<app.nocturne.model.MediaEntry.Song>().map { it.track }
                    .filter { it.key != track.key && norm(it.title).let { t -> t.contains(want) || want.contains(t) } }
                    .filter { track.durationMs <= 0 || it.durationMs <= 0 || kotlin.math.abs(it.durationMs - track.durationMs) < 20_000 }
                    .filter { app.nocturne.source.YouTubeMusicProvider.sure(title, artists, track.durationMs, it) }
                    .sortedByDescending { c -> c.artists.count { norm(it.name).let { a -> a.isNotEmpty() && norm(artist).contains(a) } } }
                for (c in found.take(4)) {
                    val s = runCatching { p.stream(c, q) }.getOrNull()?.takeIf(ok) ?: continue
                    return if (PlaybackFallback.standsIn(track.source, src)) s.copy(notice = PlaybackFallback.notice(src, error)) else s
                }
            }
        }
        return null
    }

    private fun norm(s: String) = s.lowercase()
        .replace(Regex("\\(.*?\\)|\\[.*?]|feat\\..*|ft\\..*"), "")
        .onlyWordChars(' ')
        .trim()

    // a stalled extraction (slow CDN, dropped connection) gets a second attempt in parallel; first answer wins
    private suspend fun <T> hedged(after: Long, block: suspend () -> T): T {
        val out = kotlinx.coroutines.channels.Channel<Result<T>>(kotlinx.coroutines.channels.Channel.UNLIMITED)
        val jobs = mutableListOf(scope.launch(Dispatchers.Default) { out.send(runCatching { block() }) })
        var pending = 1
        try {
            while (true) {
                val r = if (jobs.size == 1) withTimeoutOrNull(after) { out.receive() } else out.receive()
                if (r == null) {
                    jobs += scope.launch(Dispatchers.Default) { out.send(runCatching { block() }) }
                    pending++
                    continue
                }
                pending--
                r.onSuccess { return it }
                val e = r.exceptionOrNull()!!
                if (e is kotlinx.coroutines.CancellationException || pending == 0) throw e
            }
        } finally {
            jobs.forEach { it.cancel() }
        }
    }

    private val hoverGate = kotlinx.coroutines.sync.Semaphore(2)

    /** Warms the stream for [track] (hovered row, opened page) so a click starts at once. */
    fun prefetch(track: Track) {
        if (engine.fake || track.source == Source.LOCAL) return
        val key = track.key + ":" + settings.value.audioQuality
        if (streamCache[key]?.takeIf { it.fresh() } != null || inFlight[key]?.isActive == true) return
        if (!hoverGate.tryAcquire()) return
        scope.launch {
            try { runCatching { resolve(track) } } finally { hoverGate.release() }
        }
    }

    private fun prefetchNext() {
        prefetchJob?.cancel()
        prefetchJob = scope.launch {
            delay(400)
            val s = _state.value
            listOfNotNull(s.queue.getOrNull(s.index + 1), s.queue.getOrNull(s.index + 2)).forEach { t ->
                runCatching { resolve(t) }
            }
            s.queue.getOrNull(s.index + 1)?.let { if (vocalWanted()) instrumentals.prefetch(it) }
        }
    }

    private fun loadCurrent(startMs: Long, playWhenReady: Boolean, startAt: (() -> Long)? = null) {
        val track = _state.value.current ?: return
        if (noRecord != track.key) { noRecord = null; recordedKey = null }
        userPaused = !playWhenReady
        endWatch = null
        remote?.let { r ->
            val s = _state.value
            val from = (s.index - 50).coerceAtLeast(0)
            r.load(s.queue.subList(from, minOf(s.queue.size, from + 200)), s.index - from, startMs, playWhenReady, s.queueTitle)
            loadedKey = track.key
            _state.update { it.copy(positionMs = startMs, durationMs = track.durationMs, isPlaying = playWhenReady, isBuffering = false, error = null) }
            return
        }
        loadJob?.cancel()
        preloaded = null
        handoff = null
        if (extKey != null) { if (external?.handles(track) == true && !synced) { extJob?.cancel(); extKey = null } else stopExternal() }
        recovery.reset()
        val gen = ++loadGen
        loadingKey = track.key
        loadedKey = null
        pendingPlay = null
        pendingStartMs = null
        overlap = null
        overlapKey = null
        armedKey = null
        noGapless = null
        engine.stop()
        swapJob?.cancel()
        _state.update { it.copy(positionMs = startMs, durationMs = track.durationMs, isBuffering = true, error = null, instrumental = false) }
        applyEffects()
        queueChanged()
        if (extSkip != track.key || nowMillis() - extSkipAt > 120_000) extSkip = null
        loadJob = scope.launch {
            try {
                external?.takeIf { !synced && extSkip != track.key && it.handles(track) }?.let { ex ->
                    // the songs after it go along, so the other app moves on by itself even when this one sleeps in the background
                    val q0 = _state.value
                    val run = if (q0.repeat == RepeatMode.ONE) listOf(track)
                    else listOf(track) + q0.queue.drop(q0.index + 1).take(49).takeWhile { ex.handles(it) }
                    extSince = nowMillis()
                    val started = runCatching { ex.start(run, startMs, playWhenReady) }
                    started.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it }
                    if (started.isSuccess) {
                        if (_state.value.current?.key != track.key) {
                            val now = _state.value.current
                            if (playWhenReady && (now == null || !ex.handles(now))) scope.launch { runCatching { ex.command("pause") } }
                            if (gen == loadGen) loadingKey = null
                            return@launch
                        }
                        extKey = track.key
                        loadedKey = track.key
                        loadingKey = null
                        // started for real, or only noted (paused) and nothing sent yet
                        extHeard = playWhenReady
                        extClock.reset(track.id, startMs, track.durationMs, playWhenReady, nowMillis())
                        val play = pendingPlay ?: playWhenReady
                        val at = pendingStartMs
                        pendingPlay = null
                        pendingStartMs = null
                        if (playWhenReady && !play) extSend(ex, "pause")
                        if (!playWhenReady && play) extSend(ex, "play")
                        if (at != null) extSend(ex, "seek", at)
                        _state.update { it.copy(positionMs = at ?: startMs, isPlaying = play, isBuffering = false, externalName = ex.name) }
                        if (play) record(track)
                        // a repeat of the switched song counts again
                        if (noRecord == track.key) noRecord = null
                        watchExternal(ex, track, run.map { it.id })
                        val s = _state.value
                        if (settings.value.autoplayRadio && s.repeat == RepeatMode.OFF && s.index >= s.queue.lastIndex - 1) fetchRadio(track, replace = false)
                        return@launch
                    }
                    started.exceptionOrNull()?.userMessage()?.let { m -> if (m != extNoticed) { extNoticed = m; notify(m) } }
                }
                // vocal remover: prefer an official instrumental (bounded wait; the lookup finishes and caches anyway)
                // the original resolves meanwhile, so a miss doesn't add the lookup time on top
                val original = if (vocalWanted()) async { runCatching { resolve(track) } } else null
                val inst = if (original != null) withTimeoutOrNull(4000) { instrumentals.find(track) } else null
                val instStream = inst?.let { i -> runCatching { resolve(i) }.getOrNull()?.copy(levelKey = i.key) }
                val stream = instStream ?: original?.await()?.getOrThrow() ?: resolve(track)
                if (_state.value.current?.key != track.key) { if (gen == loadGen) loadingKey = null; return@launch }
                val play = pendingPlay ?: playWhenReady
                val start = pendingStartMs ?: startAt?.invoke() ?: startMs
                engine.load(stream, track, start, play)
                stream.notice?.let { showMessage(it) }
                audioTrack = if (instStream != null) inst else track
                setInstrumental(instStream != null)
                loadedKey = track.key
                loadingKey = null
                pendingPlay = null
                pendingStartMs = null
                // VLC fires no buffering event for a paused start: don't leave the spinner on
                _state.update { it.copy(positionMs = start, isBuffering = if (play) it.isBuffering else false) }
                if (play) record(track)
                // a repeat of the switched song counts again
                if (noRecord == track.key) noRecord = null
                prefetchNext()
                val s = _state.value
                if (settings.value.autoplayRadio && !synced && s.repeat == RepeatMode.OFF && s.index >= s.queue.lastIndex - 1) {
                    fetchRadio(track, replace = false)
                }
            } catch (e: Throwable) {
                // a timeout inside a provider is a CancellationException too: only a real cancel (skipped) ends quietly
                if (e is kotlinx.coroutines.CancellationException && !isActive) throw e
                if (gen != loadGen) return@launch
                loadingKey = null
                val play = pendingPlay ?: playWhenReady
                val why = app.nocturne.data.NetErrors.message(e)
                app.nocturne.data.Errors.playbackFailed(track.title, e.message ?: e::class.simpleName.orEmpty())
                _state.update { it.copy(isBuffering = false, error = app.nocturne.i18n.t("Can't play “%s”: %s", track.title, why)) }
                skipFailed(track, gen, play)
            }
        }
    }

    // An instrumental plays under the original track: its loudness is its own.
    private fun ResolvedStream.forAudio(src: Track, shown: Track) = if (src.key == shown.key) this else copy(levelKey = src.key)


    // Even loudness: measured songs are remembered, so next time they start at the right level.
    private fun setUpLoudness() {
        EvenLoudness.enabled = settings.value.has(Feature.EVEN_LOUDNESS)
        EvenLoudness.memory = loudness
        loudness.changed = { loudnessSave.schedule() }
        scope.launch(Dispatchers.Default) { loudness.warm() }
        EvenLoudness.onMeasured = { key, lufs, peak -> scope.launch { loudness.put(key, lufs, peak) } }
    }

    // Crossfade: the next song starts on a second player under the last [len] ms of this one.
    // Only with its stream already resolved (prefetched), so the handoff never waits on the network.
    private fun overlapNext(len: Long): Boolean {
        val s = _state.value
        val cur = s.current ?: return false
        if (len < 1000 || engine.fake || synced || outside || s.sleepAfterTrack || s.repeat == RepeatMode.ONE) return false
        if (loadingKey != null || loadedKey != cur.key || vocalWanted() || s.instrumental || (s.sleepAtMs?.let { it - nowMillis() < SLEEP_FADE_MS } == true)) return false
        val to = followerOf(s) ?: return false
        val next = s.queue[to]
        if (external?.handles(next) == true) return false
        val stream = readyStream(next) ?: return false
        armedKey = null
        if (!engine.overlapTo(stream, next)) return false
        overlap = Overlap(nowMillis(), len)
        tookOver(s, to, next)
        overlapKey = next.key
        return true
    }

    // the song that follows the current one on its own, without the user skipping
    private fun followerOf(s: PlayerState): Int? = when {
        s.index < s.queue.lastIndex -> s.index + 1
        s.repeat == RepeatMode.ALL && s.queue.size > 1 -> 0
        else -> null
    }

    private fun forget(t: Track) {
        val gone = app.nocturne.model.AudioQuality.entries.mapNotNull { streamCache.remove(t.key + ":" + it) }
        if (gone.isNotEmpty()) saveStreams()
    }

    // only already resolved streams: a handoff never waits on the network
    private fun readyStream(t: Track): ResolvedStream? = localOverride(t)?.let { ResolvedStream(it) }
        ?: streamCache[t.key + ":" + settings.value.audioQuality]?.takeIf { it.fresh() }?.stream

    // Gapless: near the end the engine gets the next song ready so it starts the instant this one ends.
    private fun armGapless() {
        val s = _state.value
        val next = gaplessNext(s)
        if (next?.key == armedKey) return
        if (next == null) {
            armedKey = null
            engine.clearNext()
            return
        }
        val stream = readyStream(next)
        if (stream == null) {
            // the next song changed but isn't resolved yet: the old one must not take over
            if (armedKey != null) { armedKey = null; engine.clearNext() }
            return
        }
        armedKey = if (engine.queueNext(stream, next)) next.key else null
    }

    // [timed] false: whether it may still take over, whatever the engine's clock says now
    private fun gaplessNext(s: PlayerState, timed: Boolean = true): Track? {
        val set = settings.value
        val cur = s.current ?: return null
        if (!set.has(app.nocturne.data.Feature.GAPLESS) || set.crossfadeSec > 0) return null
        if (engine.fake || synced || outside || s.sleepAfterTrack || s.repeat == RepeatMode.ONE) return null
        if (loadingKey != null || loadedKey != cur.key || vocalWanted() || s.instrumental || noGapless == cur.key) return null
        if (timed && !Gapless.armNow(engine.durationMs, engine.positionMs)) return null
        val next = followerOf(s)?.let { s.queue[it] } ?: return null
        if (external?.handles(next) == true) return null
        return next
    }

    override fun onAdvanced(track: Track) {
        val gen = loadGen
        scope.launch {
            if (gen != loadGen || endedGen == gen || loadingKey != null || loadedKey == null || loadedKey != _state.value.current?.key) return@launch
            val s = _state.value
            val to = followerOf(s)
            if (to != null && s.queue[to].key == track.key && gaplessNext(s, timed = false)?.key == track.key) {
                tookOver(s, to, track)
            } else {
                // things changed in the last moment: play what really comes next
                endedGen = gen
                advanceAfterEnd()
            }
        }
    }

    // the engine already plays [next] (crossfade or gapless handoff): the queue and everything else follow
    private fun tookOver(s: PlayerState, to: Int, next: Track) {
        loadJob?.cancel()
        swapJob?.cancel()
        loadGen++
        endWatch = null
        recovery.reset()
        userPaused = false
        loadedKey = next.key
        loadingKey = null
        pendingPlay = null
        pendingStartMs = null
        audioTrack = next
        armedKey = null
        overlapKey = null
        _state.update { it.copy(index = to, positionMs = 0, durationMs = next.durationMs, error = null, instrumental = false) }
        applyEffects()
        record(next)
        queueChanged()
        if (settings.value.autoplayRadio && s.repeat == RepeatMode.OFF && to >= s.queue.lastIndex - 1) fetchRadio(next, replace = false)
    }

    // After a song that can't play: on to the next one, keeping play/pause as it was.
    private suspend fun skipFailed(track: Track, gen: Int, play: Boolean) {
        delay(1500)
        val s = _state.value
        // the user moved on or tried again meanwhile
        if (gen != loadGen || s.current?.key != track.key) return
        // everything fails (offline): stop after one round instead of cycling forever
        if (++failStreak >= minOf(s.queue.size, 5)) return
        val to = when {
            s.index < s.queue.lastIndex -> s.index + 1
            s.repeat == RepeatMode.ALL -> 0
            else -> return
        }
        _state.update { it.copy(index = to) }
        loadCurrent(0, play)
    }

    override fun onEnded() {
        if (preloaded != null || handoff != null) return
        // the crossfade, the stuck-end check and the engine can all report one end, and late:
        // only the first report for the song that is loaded now counts
        val gen = loadGen
        scope.launch {
            if (gen != loadGen || endedGen == gen || loadingKey != null || loadedKey == null || loadedKey != _state.value.current?.key) return@launch
            endedGen = gen
            advanceAfterEnd()
        }
    }

    private fun advanceAfterEnd() {
        val s = _state.value
        if (s.sleepAfterTrack) {
            userPaused = true
            _state.update { it.copy(sleepAfterTrack = false, isPlaying = false) }
            if (s.index < s.queue.lastIndex) {
                _state.update { it.copy(index = it.index + 1) }
                loadCurrent(0, false)
            } else engine.pause()
            return
        }
        // listen-together guest: the host decides what plays next
        if (synced) { _state.update { it.copy(isPlaying = false) }; return }
        if (s.repeat == RepeatMode.ONE) loadCurrent(0, true) else next()
    }

    override fun onError(error: Throwable) {
        val gen0 = loadGen
        scope.launch {
            // the song readied for a handover from the other app failed: the handover loads it the usual way
            if (handoff != null && gen0 == loadGen) { handoff = null; engine.stop(); return@launch }
            // the paused restored song failed before anyone pressed play: drop it quietly, play loads it the usual way
            if (preloaded != null && gen0 == loadGen) { preloaded = null; loadedKey = null; engine.stop(); return@launch }
            // the engine was already stopped for another song: an error from the old stream
            if (gen0 != loadGen || loadingKey != null) return@launch
            noGapless = _state.value.current?.key
            val pos = engine.positionMs
            val track0 = _state.value.current ?: return@launch
            val src = audioTrack?.takeIf { _state.value.instrumental } ?: track0
            // the link that just failed (and a readied next one, likely as old) mustn't come back from the cache
            forget(src)
            _state.value.queue.firstOrNull { it.key == armedKey }?.let { forget(it) }
            val gen = loadGen
            while (true) {
                val step = recovery.next(pos)
                if (step == Recover.GIVE_UP) break
                val stream = try {
                    when (step) {
                        Recover.FRESH -> resolve(src, fresh = true)
                        Recover.OTHER_FORMAT -> if (src.source == Source.LOCAL) null
                            else resolve(src, fresh = true, quality = Recovery.otherQuality(settings.value.audioQuality))
                        else -> alternate(src, error)
                    }?.forAudio(src, track0)
                } catch (e: Throwable) {
                    if (e is kotlinx.coroutines.CancellationException && !isActive) throw e
                    // the provider itself failed: resolve() already looked elsewhere, nothing left to try
                    if (gen != loadGen || _state.value.current?.key != track0.key) return@launch
                    break
                }
                // skipped meanwhile: don't put the old song back
                if (gen != loadGen || _state.value.current?.key != track0.key) return@launch
                if (stream == null) continue
                app.nocturne.data.AppLog.i("player", "retrying ${track0.title} (${step.name.lowercase()}) after: ${error.message}")
                overlap = null
                armedKey = null
                engine.load(stream, track0, pos, !userPaused)
                stream.notice?.let { showMessage(it) }
                return@launch
            }
            if (gen0 != loadGen) return@launch
            val track = _state.value.current
            app.nocturne.data.Errors.playbackFailed(track?.title.orEmpty(), error.message.toString())
            // the media is dead: play reloads it from here instead of poking it
            loadedKey = null
            _state.update { it.copy(isBuffering = false, isPlaying = false, positionMs = pos, error = app.nocturne.i18n.t("Playback error: %s", error.userMessage() ?: app.nocturne.data.NetErrors.message(error))) }
            // it never got going: treat it like a song that can't load. Mid-song (network gone) it waits for the user.
            if (track != null && pos < 5000) skipFailed(track, gen0, !userPaused)
        }
    }

    override fun onPlayingChanged(playing: Boolean) {
        if (preloaded != null || handoff != null) return
        if (playing) failStreak = 0
        _state.update { it.copy(isPlaying = playing, isBuffering = if (playing) false else it.isBuffering) }
        if (!playing) save(now = true)
    }

    override fun onBufferingChanged(buffering: Boolean) { if (preloaded == null && handoff == null) _state.update { it.copy(isBuffering = buffering) } }

    @kotlin.concurrent.Volatile private var saveJob: Job? = null

    // [now] for pauses (the app may be closing); the rest encode the queue off the main thread, so no frame stutters every 10 s
    private fun save(now: Boolean = false) {
        if (!settings.value.persistQueue) return
        val s = _state.value
        if (s.queue.isEmpty()) return
        val saved = SavedQueue(s.queue.take(300), s.index, currentPos(), s.queueTitle)
        saveJob?.cancel()
        if (now) { runCatching { FileStore.write(QUEUE_FILE, json.encodeToString(SavedQueue.serializer(), saved)) }; return }
        saveJob = scope.launch(Dispatchers.Default) {
            val text = runCatching { json.encodeToString(SavedQueue.serializer(), saved) }.getOrNull() ?: return@launch
            if (isActive) runCatching { FileStore.write(QUEUE_FILE, text) }
        }
    }

    // The first YouTube play of a session downloads and parses the player script (and the JIT is cold);
    // do that in the background right after launch, on a track you're likely to play anyway.
    private fun warmUp() {
        if (engine.fake) return
        // main thread: resolve() offloads the network itself, its caches are plain maps
        scope.launch {
            delay(400)
            if (loadingKey != null || (loadedKey != null && loadedKey != preloaded)) return@launch
            val lib = library.state.value
            // the songs you're most likely to start with: what's queued, the last few played, the newest likes.
            // Their stream links are cached (3 h, kept across launches), so tapping one starts at once.
            val picks = (listOfNotNull(_state.value.current) + lib.history.take(3).map { it.track } + lib.liked.take(3))
                .filter { it.source == Source.YOUTUBE_MUSIC || it.source == Source.SOUNDCLOUD }
                .distinctBy { it.key }.take(5)
                .ifEmpty { listOf(Track(id = "jfKfPfyJRdk", source = Source.YOUTUBE_MUSIC, title = "")) }
            for (t in picks) {
                // the user started something: the network is theirs now
                if (loadingKey != null && loadingKey != t.key) return@launch
                runCatching { resolve(t) }
            }
        }
    }

    private fun restore() {
        if (!settings.value.persistQueue) return
        val saved = FileStore.read(QUEUE_FILE)?.let { runCatching { json.decodeFromString(SavedQueue.serializer(), it) }.getOrNull() } ?: return
        if (saved.queue.isEmpty()) return
        _state.update { it.copy(queue = saved.queue.toList(), index = saved.index.coerceIn(0, saved.queue.lastIndex), positionMs = saved.positionMs, queueTitle = saved.title) }
        originalOrder = saved.queue
        if (settings.value.resumeOnStart) loadCurrent(saved.positionMs, true)
        // resolve the song that's up first right away, in the background, so pressing play is instant
        else scope.launch {
            val t = _state.value.current ?: return@launch
            val stream = runCatching { resolve(t) }.getOrNull() ?: return@launch
            if (settings.value.has(app.nocturne.data.Feature.QUICK_START)) preload(t, stream)
        }
    }

    // Quick start: open the restored song paused (connection made, first audio buffered), so Play only unpauses it.
    private fun preload(track: Track, stream: ResolvedStream) {
        val s = _state.value
        if (!engine.preloads || outside || synced || vocalWanted() || external?.handles(track) == true) return
        if (s.current?.key != track.key || s.isPlaying || loadingKey != null || loadedKey != null) return
        preloaded = track.key
        userPaused = true
        engine.preload(stream, track, s.positionMs)
        audioTrack = track
        loadedKey = track.key
    }

    companion object {
        private const val QUEUE_FILE = "queue.json"
        private const val STREAM_FILE = "streams.json"
        private const val LOUDNESS_FILE = "loudness.json"
        private const val STREAM_TTL = 3 * 60 * 60 * 1000L
        private const val STREAM_MAX = 300
        private const val HEDGE_MS = 4500L
        // radio songs one fetch adds at most
        private const val MAX_RADIO = 40
        private const val SLEEP_FADE_MS = 30_000L
        private const val WAKE_FADE_MS = 60_000L
        // the other app silent this long while playing: it's gone, play here
        private const val OUTAGE_MS = 6000L
        // a song for the other app's own queue goes in only this late, so a skip leaves little behind there
        private const val ENQUEUE_EARLIEST = 5000L
        private const val ENQUEUE_LATEST = 1200L
        private const val ENQUEUE_TIMEOUT_MS = 2500L
        // a song that plays here after the other app's one gets opened this early
        private const val HANDOFF_PREP_MS = 8000L
    }
}

internal object Gapless {
    /** How long before the end the next song gets readied. */
    const val ARM_MS = 30_000L

    fun armNow(durationMs: Long, positionMs: Long): Boolean = durationMs > 0 && durationMs - positionMs <= ARM_MS
}

/** The service only had its 30 s clip of the song. */
class PreviewOnlyException : Exception("Only a preview of this song is available")

/** What to try when the engine can't play a stream, in order. */
internal enum class Recover { FRESH, OTHER_FORMAT, OTHER_SOURCE, GIVE_UP }

/**
 * Engine errors for one load: a fresh link first (the old one expired), then another format, then the
 * same song elsewhere. After half a minute that played fine it starts over (flaky Wi-Fi, network switch).
 */
internal class Recovery {
    private var step = 0
    private var at = 0L

    fun reset() { step = 0 }

    fun next(posMs: Long): Recover {
        if (step > 0 && posMs - at > 30_000) step = 0
        at = posMs
        val r = Recover.entries[minOf(step, Recover.entries.lastIndex)]
        if (step < Recover.entries.lastIndex) step++
        return r
    }

    companion object {
        /** A different pick from the provider: usually another container (m4a vs webm/opus). */
        fun otherQuality(q: app.nocturne.model.AudioQuality) =
            if (q == app.nocturne.model.AudioQuality.HIGH) app.nocturne.model.AudioQuality.NORMAL else app.nocturne.model.AudioQuality.HIGH
    }
}

/** Where to look for a playable copy when the chosen one fails. */
object PlaybackFallback {
    // full songs only: Apple Music, Deezer (and Spotify without Connect) are 30 s previews
    private val FULL = listOf(Source.YOUTUBE_MUSIC, Source.SOUNDCLOUD)

    fun sources(original: Source, error: Throwable, enabled: Set<Source>): List<Source> {
        // radio, podcasts and files have no "same song elsewhere"
        if (original == Source.LOCAL) return emptyList()
        val bot = app.nocturne.data.NetErrors.botCheck(error)
        val age = app.nocturne.data.NetErrors.ageRestricted(error)
        return FULL.filter { it in enabled }.filterNot { src ->
            // never poke at YouTube's checks: a bot wall or an age gate means another service, not another YouTube try
            src == Source.YOUTUBE_MUSIC && (bot || (age && original == Source.YOUTUBE_MUSIC))
        }
    }

    /** Worth a word: Spotify, Apple Music and Deezer songs play from YouTube Music anyway. */
    fun standsIn(original: Source, via: Source): Boolean {
        val usual = if (original == Source.SPOTIFY || original == Source.APPLE_MUSIC || original == Source.DEEZER) Source.YOUTUBE_MUSIC else original
        return via != usual
    }

    /** Services whose own copy is the full song: a preview from them is worth replacing. */
    fun fullSong(source: Source) = source in FULL

    /**
     * What to search for: the song as listed, and for SoundCloud uploads titled "Artist - Song"
     * (the uploader isn't the artist there) that split too.
     */
    fun guesses(track: Track): List<Pair<String, List<String>>> {
        val listed = track.title to track.artists.map { it.name }.ifEmpty { listOf("") }
        if (track.source != Source.SOUNDCLOUD) return listOf(listed)
        val parts = track.title.split(" - ", " – ", " — ", limit = 2).map { it.trim() }
        if (parts.size < 2 || parts.any { it.isEmpty() }) return listOf(listed)
        return listOf(listed, parts[1] to listOf(parts[0]))
    }

    fun notice(via: Source, error: Throwable): String {
        val played = app.nocturne.i18n.t("Played from %s instead", via.label)
        return if (app.nocturne.data.NetErrors.botCheck(error)) app.nocturne.data.NetErrors.botCheckMessage() + ". " + played else played
    }
}

