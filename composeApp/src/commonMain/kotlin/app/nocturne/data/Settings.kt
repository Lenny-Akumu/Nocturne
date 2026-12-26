package app.nocturne.data

import app.nocturne.FileStore
import app.nocturne.model.AudioQuality
import app.nocturne.model.Source
import app.nocturne.model.isOnline
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
enum class ThemeMode(val label: String) { SYSTEM("Follow system"), LIGHT("Light"), DARK("Dark") }

@Serializable
enum class PlayerBackground(val label: String) { GRADIENT("Gradient"), BLUR("Blurred artwork"), LIVE("Live video"), SOLID("Solid") }

@Serializable
enum class WindowBackdrop(val label: String) { MICA("Mica"), MICA_ALT("Mica Alt"), ACRYLIC("Acrylic"), NONE("None") }

@Serializable
enum class DesignStyle(val label: String) { MATERIAL("Material You 3"), GLASS("Liquid Glass"), WINDOWS("Windows"), LINUX("Linux"), PIXEL("Pixel"), TERMINAL("Arch"), ARCH("Terminal") }

fun defaultDesignStyle(): DesignStyle = when (app.nocturne.platformKind) {
    app.nocturne.PlatformKind.IOS -> DesignStyle.GLASS
    app.nocturne.PlatformKind.DESKTOP -> DesignStyle.WINDOWS
    else -> DesignStyle.MATERIAL
}

@Serializable
enum class ChristianTheme(val label: String) { HEAVEN("Heaven"), CATHEDRAL("Cathedral"), ICON("Icon"), CALVARY("Calvary"), MINIMAL("Minimal") }

@Serializable
enum class IconBackground(val label: String) { NONE("None"), ACRYLIC("Acrylic circle"), CIRCLE("Black circle"), SQUARE("Black rounded square") }

@Serializable
enum class IconPalette(val label: String) {
    STANDARD("Standard"), SYSTEM("System"), OCEAN("Ocean"), SUNSET("Sunset"), EMERALD("Emerald"),
    ROSE("Rose"), GOLD("Gold"), MONO("Mono"), AURORA("Aurora"),
}

@Serializable
enum class SeekBarStyle(val label: String) { NATIVE("Style default"), WAVE("Wave"), BAR("Line"), DOT("Dot"), SPECTRUM("Spectrum") }

@Serializable
enum class LyricsAlign(val label: String) { START("Left"), CENTER("Center") }

@Serializable
data class Settings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    // Material You 3 with dynamic color: "artwork" = the playing song, "system" = wallpaper / accent colors
    val colorSource: String = "artwork",
    val accentColor: Long = 0xFF7C5CFF,
    val pureBlack: Boolean = false,
    val playerBackground: PlayerBackground = PlayerBackground.GRADIENT,
    val seekBarStyle: SeekBarStyle = SeekBarStyle.NATIVE,
    val animatedBackground: Boolean = true,
    val playerArtworkTint: Boolean = true,
    // full player: control size and the panel behind them (0 = none, 1 = the design's own, 2 = twice as solid)
    val playerButtonScale: Float = 1f,
    val playerActionsHeight: Float = 1f,
    // Glass home: mixes as a cover-flow deck, or the plain row of cards
    val mixDeck: Boolean = true,
    // side menu (PC) / bottom bar (phone): order by Screen name, and the ones taken out
    val navOrder: List<String> = emptyList(),
    val navHidden: Set<String> = emptySet(),
    // podcasts / radio taken out everywhere: menus, Library tabs, Home rows, the car
    val hidePodcasts: Boolean = false,
    val hideRadio: Boolean = false,
    // PC side menu opened wide: labels and recent playlists
    val sideMenuWide: Boolean = true,
    // Settings → Features: name → on; missing = the feature's default
    val features: Map<String, Boolean> = emptyMap(),
    val playerPanelOpacity: Float = 1f,
    val playerPanel: Boolean = true,
    // panel grows/shrinks around the buttons, 0.5..1.5
    val playerPanelSize: Float = 1f,
    val showSourceBadges: Boolean = true,
    val windowBackdrop: WindowBackdrop = WindowBackdrop.MICA,
    val compactLists: Boolean = false,
    val swipeLeft: String = "remove",
    val foldersHintDismissed: Boolean = false,
    val lyricsOffsetMs: Int = 0,
    val bluetoothDelayMs: Int = 180,
    val playlistSort: Map<String, String> = emptyMap(),
    val swipeRight: String = "play_next",
    val uiScale: Float = 1f,
    val refreshRate: Int = 0, // display refresh in Hz; 0 = auto
    val designStyle: DesignStyle = defaultDesignStyle(),
    val colorStyle: String = "TonalSpot",
    val customColors: Map<String, Long> = emptyMap(),
    val fontStyle: String = "default",
    val iconBackground: IconBackground = IconBackground.SQUARE,
    val iconPalette: IconPalette = IconPalette.STANDARD,

    val enabledSources: Set<Source> = setOf(Source.YOUTUBE_MUSIC, Source.SOUNDCLOUD, Source.SPOTIFY, Source.APPLE_MUSIC, Source.DEEZER),
    /** Apple Music and Deezer were switched on once for existing users; later choices stay. */
    val catalogSourcesAdded: Boolean = false,
    val homeHidden: Set<String> = emptySet(),
    val offerErrorReports: Boolean = true,
    val defaultSearchSource: Source = Source.YOUTUBE_MUSIC,
    /** Order of services on Home (and wherever they're listed together). */
    val sourceOrder: List<Source> = emptyList(),
    /** false: likes stay in Nocturne, nothing goes to or comes from the services. */
    val platformLikes: Boolean = true,
    /** Spotify songs play in the Spotify app (Connect, Premium) instead of their YouTube Music copy. */
    val spotifyConnect: Boolean = true,
    /** LibraryTab names in the user's order; the first opens by default. */
    val libraryTabs: List<String> = emptyList(),
    /** Sections switched off on Library → Accounts: "nocturne:liked", "nocturne:playlists", source names. */
    val accountsHidden: Set<String> = emptySet(),
    val nocturneFirst: Boolean = true,
    val contentLanguage: String = "en",
    val contentCountry: String = "US",
    val localeConfigured: Boolean = false,
    val hideExplicit: Boolean = false,
    val noRussian: Boolean = false,
    val searchSuggestions: Boolean = true,

    val audioQuality: AudioQuality = AudioQuality.HIGH,
    val autoplayRadio: Boolean = true,
    val persistQueue: Boolean = true,
    val skipSilence: Boolean = false,
    val resumeOnStart: Boolean = false,
    val stopOnTaskRemoved: Boolean = false,
    val seekStepSeconds: Int = 10,
    val volume: Float = 1f,
    val playbackSpeed: Float = 1f,
    /** The speed a version preset (Slowed, Nightcore…) set; 0 once changed by hand, -1 from before this was kept. */
    val versionSpeed: Float = -1f,
    val eqEnabled: Boolean = false,
    val eqPreset: String = "Default",
    val eqGains: List<Float> = List(6) { 0f },
    /** Room reverb 0..1 (slowed + reverb). */
    val reverb: Float = 0f,
    val customEqPresets: Map<String, List<Float>> = emptyMap(),
    val startupIntro: Boolean = true,
    val startupSound: Boolean = true,
    // Santa's laugh instead of the chime while a winter icon is on
    val santaSound: Boolean = true,
    val seasonalEffects: Boolean = true,
    // less blur and motion; null = auto, on for weak devices
    val lighterEffects: Boolean? = null,
    val customTitleBar: Boolean = true,
    val downloadFolder: String = "",
    val halloweenIcon: Boolean = false,
    // 1..6 = WINTER_ICONS, 0 = off
    val winterIcon: Int = 4,
    val fluentIcons: Boolean = true,
    val alarmOn: Boolean = false,
    val lyricsWidget: Boolean = false,
    val backgroundBlur: Float = 10f,
    val nickname: String = "",
    val lyricsWidgetCorner: Int = 3,
    val lyricsWidgetOnTop: Boolean = false,
    val alarmMinute: Int = 7 * 60,
    val showVideo: Boolean = false,
    val crossfadeSec: Int = 0,
    val releaseAlerts: Boolean = true,
    val socialAlerts: Boolean = true,
    val downloadQuality: AudioQuality = AudioQuality.HIGH,
    val autoDownload: Boolean = false,
    val autoDownloadSmart: Boolean = true,
    val autoDownloadWifiOnly: Boolean = true,
    val localFolders: List<String> = emptyList(),
    val normalizeVolume: Boolean = false,
    val spatialAudio: Boolean = false,
    val eightD: Boolean = false,
    val vocalRemover: Boolean = false,
    val videoFullWidth: Boolean = false,

    val showLyrics: Boolean = true,
    val lyricsTextSize: Int = 26,
    val lyricsAlign: LyricsAlign = LyricsAlign.START,

    val cacheSizeMb: Int = 512,

    val spotifyClientId: String = "",
    val spotifyClientSecret: String = "",

    val hotkeys: Map<String, String> = emptyMap(),
    val globalHotkeys: Boolean = true,
    val closeToTray: Boolean = true,
    val christianUnlocked: Boolean = false,
    val christian: Boolean = false,
    val christianTheme: ChristianTheme = ChristianTheme.CATHEDRAL,
    val christianSince: Long = 0,
    val christianPlaylist: Boolean = false,
    val christianChoir: Boolean = false,
    val trayHintShown: Boolean = false,
    val floatingPlayer: Boolean = false,
    /** Linux: 0 floating window, 1 Waybar panel widget. */
    val floatingMode: Int = 0,
    val floatingScale: Float = 1f,
    val floatingStyle: Int = 0,
    /** Thin vertical bar instead of the horizontal pill. */
    val floatingVertical: Boolean = false,
    val floatingAnchor: Int = 1,
    val floatingButtons: Set<String> = setOf("prev", "next", "like", "volume", "seek"),
    val floatingX: Int = Int.MIN_VALUE,
    val windowX: Int = Int.MIN_VALUE,
    val windowY: Int = Int.MIN_VALUE,
    val windowW: Int = 1280,
    val windowH: Int = 820,
    val windowMaximized: Boolean = false,
    val floatingY: Int = Int.MIN_VALUE,
    val uiLanguage: String = "system",
    /** Version whose "What's new" was shown; empty = fresh install. */
    val lastSeenVersion: String = "",

    val discordRpc: Boolean = true,
    val discordAppId: String = "",
    val discordDetails: String = "{title}",
    val discordState: String = "{artist}",
    val discordLargeText: String = "{album}",
    val discordSmallText: String = "{source}",
    val discordButton: String = "Listen on {source}",
    val discordActivityType: Int = 2,
    val discordStatusDisplay: Int = 2,
    val discordShowArtwork: Boolean = true,
    val discordShowSource: Boolean = true,
    val discordShowTime: Boolean = true,
    val discordShowButton: Boolean = true,
    val discordShowPaused: Boolean = false,

    val autoCheckUpdates: Boolean = true,
    val skippedVersion: String = "",
    /** 0..99, picked once per install for staged rollouts (-1 = not yet); local only. */
    val updateBucket: Int = -1,

    val pauseHistory: Boolean = false,
    val pauseSearchHistory: Boolean = false,
    /** Friends see what's playing (Nocturne account). */
    val shareListening: Boolean = true,

    val deviceName: String = "",
    val syncLikes: Boolean = true,
    val syncPlaylists: Boolean = true,
    val syncHistory: Boolean = true,
    val remoteControl: Boolean = true,
    /** Keep controlling the device we played on (Spotify Connect style). */
    val stayConnected: Boolean = false,
    val connectedDevice: String? = null,
    val lyricsTranslate: Boolean = false,
    /** AudD token for song recognition; empty uses the free daily quota. */
    val auddToken: String = "",
    val lastfmKey: String = "",
    val lastfmSecret: String = "",
    val lastfmUser: String = "",
    val lastfmScrobble: Boolean = true,
    val smartPlaylists: List<SmartPlaylist> = emptyList(),
    val podcasts: List<PodcastSub> = emptyList(),
    /** Episode guid -> resume position. */
    val episodePositions: Map<String, Long> = emptyMap(),
    val podcastSpeed: Float = 1f,
    /** Radio: country code ("" = content country), favourites and recently played stations. */
    val radioCountry: String = "",
    /** First-run setup finished (bumped when the setup gains steps worth showing again). */
    val onboarded: Int = 0,
    val radioFavorites: List<RadioStation> = emptyList(),
    val radioRecent: List<RadioStation> = emptyList(),
    /** Achievement id -> unlock time. */
    val achievements: Map<String, Long> = emptyMap(),
    val capsuleDismissed: String = "",
    val recapDismissed: String = "",
)

class SettingsStore {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true; prettyPrint = true }
    private val _state = MutableStateFlow(load())
    val state: StateFlow<Settings> = _state.asStateFlow()
    val value: Settings get() = _state.value

    private fun load(): Settings {
        val text = FileStore.read(FILE) ?: return Settings()
        return runCatching {
            val s = json.decodeFromString<Settings>(text)
            val obj = json.parseToJsonElement(text).jsonObject
            // Migrate the old liquidGlass toggle.
            val m = if ("designStyle" !in obj && obj["liquidGlass"]?.jsonPrimitive?.booleanOrNull == true) s.copy(designStyle = DesignStyle.GLASS) else s
            // -1/-1 used to mean "not placed yet"
            if (m.floatingX == -1 && m.floatingY == -1) m.copy(floatingX = Int.MIN_VALUE, floatingY = Int.MIN_VALUE) else m
        }.getOrNull() ?: Settings()
    }

    private val saver = Persist(FILE) { json.encodeToString(Settings.serializer(), _state.value) }

    fun update(transform: (Settings) -> Settings) {
        val before = _state.value
        _state.update(transform)
        if (_state.value != before) saver.schedule()
    }

    fun reset() = update { Settings() }

    companion object {
        private const val FILE = "settings.json"
    }
}

/** Services Home, radio, autoplay and recommendations draw from: switched on and not hidden on Home. */
val Settings.suggestSources: Set<Source> get() =
    enabledSources.filterTo(mutableSetOf()) { HomeBlocks.sourceKey(it) !in homeHidden }.ifEmpty { enabledSources }

/** Services switched off under "Suggestions from" (not the ones off app-wide). */
val Settings.suggestOff: Set<Source> get() = (enabledSources - suggestSources)

fun Settings.suggests(s: Source): Boolean = s !in suggestOff

/** Search leads with this one: the default search source if it still suggests, else the first that does. */
val Settings.primarySource: Source get() =
    defaultSearchSource.takeIf { it in suggestSources } ?: orderedSources(sourceOrder).firstOrNull { it in suggestSources } ?: defaultSearchSource

/** Online services in the user's order; ones missing from [order] keep their usual place after it. */
fun orderedSources(order: List<Source>): List<Source> =
    (order.filter { it.isOnline } + Source.entries.filter { it.isOnline }).distinct()

/** Names of what the user switched off app-wide ("Podcasts", "Radio"), as Screen / tab names spell them. */
val Settings.hiddenAudio: Set<String> get() = buildSet {
    if (hidePodcasts) add("Podcasts")
    if (hideRadio) add("Radio")
}

