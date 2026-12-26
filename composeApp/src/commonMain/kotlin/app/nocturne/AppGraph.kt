package app.nocturne

import app.nocturne.data.suggestSources
import app.nocturne.data.suggests
import app.nocturne.data.primarySource
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withTimeout
import app.nocturne.data.AccountsStore
import app.nocturne.data.has
import app.nocturne.data.isCancellation
import app.nocturne.data.Library
import app.nocturne.data.SettingsStore
import app.nocturne.data.Updater
import app.nocturne.model.MediaEntry
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.source.Rating
import app.nocturne.player.AudioEngine
import app.nocturne.player.PlayerController
import app.nocturne.source.InnerTube
import app.nocturne.source.LyricsProvider
import app.nocturne.source.MusicProvider
import app.nocturne.source.SoundCloudProvider
import app.nocturne.source.SourceUnavailableException
import app.nocturne.source.SpotifyProvider
import app.nocturne.source.comments
import app.nocturne.source.commentsPage
import app.nocturne.source.commentsBySearch
import app.nocturne.source.YouTubeMusicProvider
import app.nocturne.source.createNewPipeBackend
import app.nocturne.ui.Navigator
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch

class AppGraph(val engine: AudioEngine) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + app.nocturne.data.Errors.handler)
    val settings = SettingsStore().also { store ->
        if (!store.value.localeConfigured) {
            val (lang, country) = systemLocale()
            store.update { it.copy(contentLanguage = lang, contentCountry = country, localeConfigured = true) }
        }
    }
    init {
        // one time: Apple Music and Deezer on for everyone, then the user's choice wins.
        // Both stay per device (never synced), so this can't undo an opt-out made on another device.
        if (!settings.value.catalogSourcesAdded) settings.update {
            it.copy(enabledSources = it.enabledSources + Source.APPLE_MUSIC + Source.DEEZER, catalogSourcesAdded = true)
        }
    }
    val library = Library(settings)
    val accounts = AccountsStore()
    val http = app.nocturne.data.appHttpClient()

    private val newPipe: app.nocturne.source.NewPipeBackend =
        if (settings.value.has(app.nocturne.data.Feature.QUICK_START)) app.nocturne.source.BackgroundNewPipe(scope, settings.value.contentLanguage, settings.value.contentCountry)
        else createNewPipeBackend().also { it.init(settings.value.contentLanguage, settings.value.contentCountry) }
    private val innerTube = InnerTube(
        http,
        locale = { settings.value.contentLanguage to settings.value.contentCountry },
        cookie = { accounts.value.youtubeCookie },
        onCookie = { fresh -> accounts.update { it.copy(youtubeCookie = fresh) } },
    )

    val youtube = YouTubeMusicProvider(innerTube, newPipe, { accounts.value.youtubeSignedIn }, { accounts.value.youtubeName })
    val soundcloud = SoundCloudProvider(newPipe, http, accounts)
    val spotify = SpotifyProvider(
        http,
        credentials = { settings.value.spotifyClientId.trim().ifBlank { BuildInfo.SPOTIFY_CLIENT_ID } to settings.value.spotifyClientSecret.trim() },
        market = { settings.value.contentCountry },
        youtube = youtube,
        accounts = accounts,
    )
    val appleMusic = app.nocturne.source.AppleMusicProvider(http, { settings.value.contentCountry }, youtube)
    val deezer = app.nocturne.source.DeezerProvider(http, youtube)
    val lyrics = LyricsProvider(http, innerTube)
    val translator = app.nocturne.source.Translator(http)
    val lyricSearch = app.nocturne.source.LyricSearch(http)
    val local = app.nocturne.source.LocalProvider(settings)

    private val allProviders: Map<Source, MusicProvider> = mapOf(
        Source.YOUTUBE_MUSIC to youtube,
        Source.SPOTIFY to spotify,
        Source.SOUNDCLOUD to soundcloud,
        Source.APPLE_MUSIC to appleMusic,
        Source.DEEZER to deezer,
        Source.LOCAL to local,
    )

    val player = PlayerController(engine, allProviders, settings, library, scope).also { p ->
        p.external = app.nocturne.source.SpotifyConnect(spotify) { settings.value.spotifyConnect }
    }
    val remotePlaylists = app.nocturne.data.RemotePlaylists(
        scope,
        accounts = { enabledProviders().filter { it.source != Source.LOCAL && it.isSignedIn } },
        provider = { provider(it) },
        notify = { toast(it) },
    )
    private var toastJob: kotlinx.coroutines.Job? = null

    // Short auto-dismissing notice on the app snackbar.
    val undoAction = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, () -> Unit>?>(null)

    private val toastGate = app.nocturne.data.ToastGate()

    fun toast(msg: String, undo: (() -> Unit)? = null) {
        // a coroutine's cancel text is never news to a person
        if (msg.isBlank() || app.nocturne.data.NetErrors.looksCancelled(msg)) return
        val fresh = toastGate.allow(msg, app.nocturne.nowMillis(), onScreen = player.state.value.error == msg)
        // the same text again: keep the one on screen, but the newest undo wins
        if (!fresh && undo == null) return
        if (fresh) app.nocturne.data.AppLog.i("toast", msg)
        undoAction.value = undo?.let { msg to it }
        player.showMessage(msg)
        toastJob?.cancel()
        toastJob = scope.launch {
            kotlinx.coroutines.delay(if (undo != null) 6000 else 4000)
            if (player.state.value.error == msg) player.dismissError()
        }
    }

    fun runUndo() {
        val u = undoAction.value ?: return
        undoAction.value = null
        player.dismissError()
        u.second()
    }
    init { player.notify = { toast(it) } }
    val cast = app.nocturne.cast.CastSession(this, scope)
    val party = app.nocturne.party.Party(this, scope)
    val coPlaylists = app.nocturne.party.CoPlaylists(this, scope)
    val blend = app.nocturne.party.Blend(this, scope)
    val sync = app.nocturne.sync.DeviceSync(this, scope)
    val cloud = app.nocturne.data.Cloud(this, scope)
    val social = app.nocturne.data.Social(this, scope)
    val dailyMixes = app.nocturne.data.DailyMixes(this)
    val downloads = app.nocturne.data.Downloads(scope, refresh = { t -> player.downloadStream(t, settings.value.downloadQuality, fresh = true) }) { t -> player.downloadStream(t, settings.value.downloadQuality) }.also { d ->
        player.localOverride = { t -> d.uriFor(t) }
    }
    val navigator = Navigator()
    val updater = Updater(http, settings)

    init {
        app.nocturne.i18n.I18n.apply(settings.value.uiLanguage)
        app.nocturne.ui.christian.Christian.sync(settings.value)
        scope.launch { settings.state.collect { app.nocturne.ui.christian.Christian.sync(it) } }
        scope.launch { kotlinx.coroutines.delay(6000); runCatching { app.nocturne.ui.christian.seedServicePlaylist(this@AppGraph) } }
        scope.launch { kotlinx.coroutines.delay(4000); runCatching { app.nocturne.data.Recaps.archive(library) } }
        scope.launch { runCatching { app.nocturne.data.LinkedPlaylists.loop(this@AppGraph) } }
        cloud.start()
        social.start()
        app.nocturne.data.AppLog.i("app", "start · " + app.nocturne.data.Errors.info())
        scope.launch { kotlinx.coroutines.delay(2500); app.nocturne.data.Errors.checkLastCrash() }
        // launcher icon follows the setting after an update changed its default
        scope.launch {
            kotlinx.coroutines.delay(1500)
            settings.value.let { s -> if (s.winterIcon > 0 && !s.halloweenIcon) runCatching { app.nocturne.ui.applyAppIcon(s.iconBackground, s.iconPalette, false, s.winterIcon) } }
        }
        scope.launch {
            settings.state.distinctUntilChangedBy { it.uiLanguage }.drop(1).collect { app.nocturne.i18n.I18n.apply(it.uiLanguage) }
        }
        scope.launch { kotlinx.coroutines.delay(3000); refreshYouTubeAvatar() }
        // every launch: likes and playlists of connected accounts, a moment after the window is up
        scope.launch {
            kotlinx.coroutines.delay(2500)
            runCatching { syncLikes(force = true) }
            runCatching { remotePlaylists.refresh(force = true) }
        }
        app.nocturne.data.Achievements.start(this)
        app.nocturne.data.Podcasts.start(this)
        app.nocturne.data.LastFm.start(this)
        app.nocturne.data.AutoDownloads.start(this)
        coPlaylists.start()
        blend.start()
        // wake-up alarm while the app runs (minute resolution, once per day)
        scope.launch {
            var firedOn = -1L
            while (true) {
                kotlinx.coroutines.delay(15_000)
                val st = settings.value
                val day = nowMillis() / 86_400_000L
                if (st.alarmOn && minuteOfDay() == st.alarmMinute && firedOn != day) {
                    firedOn = day
                    val lib = library.state.value
                    player.wake((lib.liked + lib.history.map { it.track }).distinctBy { it.key }.take(200))
                }
            }
        }
        scope.launch {
            kotlinx.coroutines.delay(4000)
            while (true) {
                if (settings.value.autoCheckUpdates && updater.state.value is app.nocturne.data.UpdateState.Idle) {
                    runCatching { updater.check(manual = false) }
                }
                kotlinx.coroutines.delay(6 * 60 * 60_000L)
            }
        }
        scope.launch {
            kotlinx.coroutines.delay(6000)
            runCatching { syncLikes(force = true) }
        }
        scope.launch {
            kotlinx.coroutines.delay(45_000)
            val watcher = app.nocturne.data.ReleaseWatcher(this@AppGraph)
            while (true) {
                if (settings.value.releaseAlerts) runCatching { watcher.check() }
                kotlinx.coroutines.delay(6 * 60 * 60_000L)
            }
        }
        watchNocturneLinks()
        scope.launch {
            kotlinx.coroutines.flow.combine(player.state, settings.state) { p, s ->
                if (s.showVideo || s.playerBackground == app.nocturne.data.PlayerBackground.LIVE) listOfNotNull(p.current, p.queue.getOrNull(p.index + 1)) else emptyList()
            }.distinctUntilChangedBy { list -> list.map { it.key } }.collect { list ->
                list.forEach { t -> launch { runCatching { provider(t.source).videoStream(t) } } }
            }
        }
        scope.launch {
            accounts.state.distinctUntilChangedBy { Triple(it.youtubeSignedIn, it.spotifySignedIn, it.soundcloudUserId) }.drop(1).collect {
                remotePlaylists.invalidate()
                runCatching { syncLikes(force = true) }
            }
        }
        scope.launch {
            settings.state.distinctUntilChangedBy { listOf(it.playbackSpeed, it.versionSpeed, it.podcastSpeed, it.eqEnabled, it.eqGains, it.skipSilence, it.normalizeVolume, it.spatialAudio, it.eightD, it.vocalRemover, it.reverb, it.has(app.nocturne.data.Feature.KEEP_PITCH)) }.drop(1).collect {
                player.applyAudioSettings()
            }
        }
        scope.launch {
            settings.state.distinctUntilChangedBy { it.contentLanguage to it.contentCountry }.drop(1).collect {
                newPipe.init(it.contentLanguage, it.contentCountry)
            }
        }
    }

    suspend fun signInYouTube(cookie: String) {
        val clean = cookie.trim().removePrefix("Cookie:").trim()
        if (!clean.contains("SAPISID")) throw SourceUnavailableException(app.nocturne.i18n.t("These cookies don't contain SAPISID — sign in on music.youtube.com first"))
        accounts.update { it.copy(youtubeCookie = clean) }
        commentsCache.clear()
        val (name, photo) = runCatching { innerTube.accountInfo() }.getOrDefault(null to null)
        accounts.update { it.copy(youtubeName = name ?: app.nocturne.i18n.t("YouTube Music user"), youtubeAvatar = photo) }
    }

    // older sign-ins never stored the photo
    suspend fun refreshYouTubeAvatar() {
        if (!accounts.value.youtubeSignedIn || accounts.value.youtubeAvatar != null) return
        val photo = runCatching { innerTube.accountInfo().second }.getOrNull() ?: return
        accounts.update { it.copy(youtubeAvatar = photo) }
    }

    private var recommendationCache: Pair<Long, List<Track>>? = null
    // a service switched off under "Suggestions from" must not linger in the cached picks
    private var recommendationSources: Set<Source> = emptySet()

    /** History or likes changed (e.g. merged from another device). */
    fun invalidateRecommendations() { recommendationCache = null }

    suspend fun recommendations(force: Boolean = false): List<Track> {
        val enabled = settings.value.suggestSources
        recommendationCache?.let { (at, list) -> if (!force && enabled == recommendationSources && nowMillis() - at < 30 * 60_000 && list.isNotEmpty()) return list }
        val d = library.state.value
        val seeds = (d.history.take(10).map { it.track } + d.liked.take(10))
            .distinctBy { it.key }
            .filter { it.source in enabled && !library.isBlocked(it) }
            .shuffled()
            .take(3)
        if (seeds.isEmpty()) return emptyList()
        val lists = kotlinx.coroutines.coroutineScope {
            seeds.map { seed -> async { runCatching { provider(seed.source).related(seed) }.getOrDefault(emptyList()) } }.awaitAll()
        }
        val recent = d.history.take(40).map { it.track.key }.toSet()
        val seen = mutableSetOf<String>()
        val perArtist = mutableMapOf<String, Int>()
        val out = mutableListOf<Track>()
        val longest = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) for (l in lists) {
            val t = l.getOrNull(i) ?: continue
            if (!seen.add(t.key) || t.key in recent || library.isBlocked(t) || !settings.value.suggests(t.source)) continue
            if (t.durationMs != 0L && t.durationMs !in 45_000L..15 * 60_000L) continue
            if (settings.value.hideExplicit && t.explicit) continue
            val artist = t.artists.firstOrNull()?.name?.lowercase().orEmpty()
            if ((perArtist[artist] ?: 0) >= 2) continue
            perArtist[artist] = (perArtist[artist] ?: 0) + 1
            out += t
        }
        val result = out.take(40)
        recommendationCache = nowMillis() to result
        recommendationSources = enabled
        return result
    }

    private var lastSync = 0L

    suspend fun syncLikes(force: Boolean = false) {
        if (!settings.value.platformLikes) return
        if (!force && nowMillis() - lastSync < 10 * 60_000) return
        lastSync = nowMillis()
        val remote = kotlinx.coroutines.coroutineScope {
            enabledProviders().filter { it.isSignedIn }.map { p -> async { runCatching { p.likedTracks() }.getOrDefault(emptyList()) } }.awaitAll()
        }
        remote.forEach { library.syncLiked(it) }
    }

    fun toggleLike(track: Track) {
        val nowLiked = !library.isLiked(track)
        library.toggleLike(track)
        if (settings.value.platformLikes) scope.launch { runCatching { provider(track.source).rate(track, if (nowLiked) Rating.LIKE else Rating.NONE) } }
    }

    fun notInterested(track: Track) {
        val wasLiked = library.state.value.liked.any { it.key == track.key }
        library.markNotInterested(track)
        player.dropTrack(track)
        scope.launch { runCatching { provider(track.source).rate(track, Rating.DISLIKE) } }
        toast(app.nocturne.i18n.t("Got it, fewer tracks like this")) {
            library.unmarkNotInterested(track)
            if (wasLiked) toggleLike(track)
            scope.launch { runCatching { provider(track.source).rate(track, if (wasLiked) Rating.LIKE else Rating.NONE) } }
        }
    }

    fun signOutYouTube() {
        accounts.update { it.copy(youtubeCookie = "", youtubeName = null, youtubeAvatar = null) }
        commentsCache.clear()
    }

    fun provider(source: Source): MusicProvider = allProviders.getValue(source)

    fun clearMemoryCaches() {
        youtube.clearVideoCache()
        lyrics.clearCache()
        recommendationCache = null
        commentsCache.clear()
    }

    fun enabledProviders(): List<MusicProvider> =
        app.nocturne.data.orderedSources(settings.value.sourceOrder).filter { it in settings.value.enabledSources }.map { allProviders.getValue(it) }

    private val commentsCache = app.nocturne.data.Lru<String, app.nocturne.source.CommentsPage>(20)

    fun forgetComments(videoId: String) { commentsCache.remove(videoId) }
    private val altComments = app.nocturne.source.AltComments(http)
    private val musicVideos = app.nocturne.data.Lru<String, String?>(500)

    private suspend fun musicVideoOf(videoId: String): String? =
        if (videoId in musicVideos) musicVideos[videoId]
        else runCatching { innerTube.musicVideoId(videoId) }.getOrNull()?.takeIf { it != videoId }.also { musicVideos[videoId] = it }

    // a mirror's first page for the song, else for its music video (audio-only uploads have comments off)
    private suspend fun mirror(videoId: String, fetch: suspend (String) -> app.nocturne.source.CommentsPage?): app.nocturne.source.CommentsPage {
        val first = runCatching { fetch(videoId) }.getOrNull()
        if (first != null && first.comments.isNotEmpty()) return first
        val mv = musicVideoOf(videoId) ?: return first ?: throw app.nocturne.source.CommentsDisabledException()
        return fetch(mv) ?: first ?: throw app.nocturne.source.CommentsDisabledException()
    }

    /** Fills the cache while the song plays, so opening comments is instant. */
    fun prefetchComments(videoId: String, query: String? = null) {
        if (videoId in commentsCache) return
        scope.launch(Dispatchers.Default) { runCatching { comments(videoId, null, query) } }
    }

    // Runs off the caller so a stuck blocking call can't hold the UI past the timeout.
    private suspend fun <T> detached(ms: Long, block: suspend () -> T): T {
        val d = scope.async(Dispatchers.Default) { block() }
        return try { withTimeout(ms) { d.await() } } finally { d.cancel() }
    }

    // Our WEB `next` parser and NewPipe race each other; the first page with comments wins and is cached.
    suspend fun comments(videoId: String, token: String? = null, query: String? = null): app.nocturne.source.CommentsPage {
        if (token != null) return detached(15_000) {
            if (token.startsWith("pp:") || token.startsWith("iv:")) altComments.page(token, videoId) ?: app.nocturne.source.CommentsPage(emptyList(), null)
            else if (token.startsWith("np:")) newPipe.comments(videoId, token) ?: app.nocturne.source.CommentsPage(emptyList(), null)
            else innerTube.commentsPage(token)
        }
        commentsCache[videoId]?.let { return it }
        // signed in, our own parser gets a head start: only its pages carry like/reply/post actions
        val wait = if (youtube.isSignedIn) 2500L else 0L
        suspend fun <T> later(block: suspend () -> T): T { kotlinx.coroutines.delay(wait); return block() }
        val attempts = listOfNotNull<suspend () -> app.nocturne.source.CommentsPage>(
            { innerTube.comments(videoId) },
            query?.takeIf { it.isNotBlank() }?.let { q -> suspend { kotlinx.coroutines.delay(800); innerTube.commentsBySearch(q, setOf(videoId)) } },
            { later { newPipe.comments(videoId, null) ?: app.nocturne.source.CommentsPage(emptyList(), null) } },
            {
                later {
                    val mv = musicVideoOf(videoId) ?: throw app.nocturne.source.CommentsDisabledException()
                    newPipe.comments(mv, null) ?: app.nocturne.source.CommentsPage(emptyList(), null)
                }
            },
        ) + altComments.piped.map { h -> suspend { later { mirror(videoId) { altComments.piped(h, it) } } } } +
            altComments.invidious.map { h -> suspend { later { mirror(videoId) { altComments.invidious(h, it) } } } }
        val out = kotlinx.coroutines.channels.Channel<Result<app.nocturne.source.CommentsPage>>(kotlinx.coroutines.channels.Channel.UNLIMITED)
        val jobs = attempts.map { a -> scope.launch(Dispatchers.Default) { out.send(runCatching { a() }) } }
        try {
            var failure: Throwable? = null
            var empty: app.nocturne.source.CommentsPage? = null
            val page = withTimeoutOrNull(18_000) {
                repeat(attempts.size) {
                    val r = out.receive()
                    val p = r.getOrNull()
                    if (p != null && p.comments.isNotEmpty()) return@withTimeoutOrNull p
                    if (p != null) empty = empty ?: p
                    r.exceptionOrNull()?.let { e -> if (failure == null || failure is app.nocturne.source.CommentsDisabledException) failure = e }
                }
                null
            }
            if (page != null) { commentsCache[videoId] = page; return page }
            empty?.let { return it }
            throw failure ?: Exception(app.nocturne.i18n.t("YouTube didn't answer in time"))
        } finally {
            jobs.forEach { it.cancel() }
        }
    }

    /** An artist page by id, or by name through the source's own search (then YouTube Music). */
    fun openArtist(name: String, id: String?, source: Source) {
        val type = app.nocturne.model.CollectionType.ARTIST
        if (id != null && source != Source.LOCAL) {
            navigator.push(app.nocturne.ui.Screen.Collection(app.nocturne.model.CollectionRef(id, source, type, name)))
            return
        }
        val clean = name.trim()
        // a search is already on its way: more taps would only stack more of the same
        if (clean.isEmpty() || artistLookup != null) return
        artistLookup = clean
        scope.launch {
            try {
                // the song's own service and YouTube Music first, then whatever else is on (a local
                // file with YouTube Music turned off still finds its artist)
                val sources = (listOf(source, Source.YOUTUBE_MUSIC) + settings.value.enabledSources).distinct()
                    .filter { it != Source.LOCAL && it in settings.value.enabledSources }
                var failure: Throwable? = null
                val ref = sources.firstNotNullOfOrNull { src ->
                    try {
                        provider(src).search(clean, app.nocturne.model.SearchFilter.ARTISTS)
                            .mapNotNull { (it as? MediaEntry.Collection)?.ref?.takeIf { r -> r.type == type } }
                            .let { list -> list.firstOrNull { it.title.equals(clean, true) } ?: list.firstOrNull() }
                    } catch (e: Exception) {
                        if (e.isCancellation()) throw e
                        failure = failure ?: e
                        null
                    }
                }
                when {
                    ref != null -> navigator.push(app.nocturne.ui.Screen.Collection(ref))
                    // no connection isn't "no such artist"
                    failure?.let { app.nocturne.data.NetErrors.unreachable(it) } == true -> toast(app.nocturne.data.NetErrors.message(failure!!))
                    else -> toast(app.nocturne.i18n.t("Couldn't find this artist"))
                }
            } finally {
                artistLookup = null
            }
        }
    }
    private var artistLookup: String? = null

    suspend fun openUrl(url: String): MediaEntry? {
        val u = app.nocturne.data.NocturneLinks.target(url) ?: url
        return allProviders.values.firstOrNull { it.canOpen(u) }?.open(u)
    }

    // a Nocturne link from outside: play the song or open the album / playlist
    private fun watchNocturneLinks() = scope.launch {
        app.nocturne.data.NocturneLinks.pending.collect { u ->
            if (u == null) return@collect
            app.nocturne.data.NocturneLinks.pending.value = null
            when (val e = runCatching { openUrl(u) }.getOrNull()) {
                is MediaEntry.Song -> player.playTrack(e.track)
                is MediaEntry.Collection -> { navigator.playerExpanded = false; navigator.push(app.nocturne.ui.Screen.Collection(e.ref)) }
                null -> toast(app.nocturne.i18n.t("This link isn't supported"))
            }
        }
    }

    // Any music link (Spotify without sign-in, Apple Music, Deezer, TikTok…): read the page's title tags into a search query.
    suspend fun linkQuery(url: String): String? = runCatching {
        val html = http.get(url) {
            header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36")
            header("Accept-Language", "en")
        }.bodyAsText()
        fun meta(name: String) = Regex("""<meta[^>]+(?:property|name)=["']$name["'][^>]+content=["']([^"']*)["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
            ?: Regex("""<meta[^>]+content=["']([^"']*)["'][^>]+(?:property|name)=["']$name["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
        val title = (meta("og:title") ?: Regex("<title>([^<]*)</title>", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1))
            ?.let(::unescapeHtml)?.trim().orEmpty()
        // Spotify: "Song · Artist · Song · 2024"; Apple: "Artist - Song"
        val artist = (meta("music:musician_description") ?: meta("twitter:audio:artist_name")
            ?: meta("og:description")?.let(::unescapeHtml)?.split(" · ")?.firstOrNull()?.takeIf { it.length < 60 })?.trim().orEmpty()
        val cleaned = title.substringBefore(" | ").removeSuffix(" - song and lyrics by").trim()
        listOf(cleaned, artist).filter { it.isNotBlank() }.distinct().joinToString(" ").takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun unescapeHtml(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'").replace("&lt;", "<").replace("&gt;", ">")

    companion object {
        lateinit var instance: AppGraph
            private set

        // asks the CDN for a cover about as big as it's drawn
        private object SizedArtwork : coil3.intercept.Interceptor {
            override suspend fun intercept(chain: coil3.intercept.Interceptor.Chain): coil3.request.ImageResult {
                val url = chain.request.data as? String ?: return chain.proceed()
                val px = maxOf((chain.size.width as? coil3.size.Dimension.Pixels)?.px ?: 0, (chain.size.height as? coil3.size.Dimension.Pixels)?.px ?: 0)
                val sized = app.nocturne.source.artworkForSize(url, px)
                return if (sized == url) chain.proceed() else chain.withRequest(chain.request.newBuilder().data(sized).build()).proceed()
            }
        }
        val ready: Boolean get() = ::instance.isInitialized

        fun init(engine: AudioEngine): AppGraph {
            if (!::instance.isInitialized) {
                // before any window asks for an image: a smaller decoded-artwork cache (disk cache unchanged)
                runCatching {
                    coil3.SingletonImageLoader.setSafe { ctx ->
                        coil3.ImageLoader.Builder(ctx)
                            .components { add(SizedArtwork) }
                            .memoryCache { coil3.memory.MemoryCache.Builder().maxSizePercent(ctx, if (platformKind == PlatformKind.DESKTOP) 0.12 else 0.14).build() }
                            .build()
                    }
                }
                instance = AppGraph(engine)
            }
            return instance
        }
    }
}
