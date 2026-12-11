package app.nocturne.data

import androidx.compose.runtime.collectAsState

/** Parts of the app that can be switched off in Settings → Features. Niche ones start off. */
enum class Feature(val title: String, val summary: String, val default: Boolean) {
    EQUALIZER("Equalizer and speed", "Sound presets, bass, playback speed", true),
    VIDEO("Music videos", "Switch the artwork to the video", true),
    COMMENTS("Comments", "YouTube Music and SoundCloud comments in the player", true),
    TRANSLATE("Lyrics translation", "Translate lyrics into your language", true),
    SLEEP_TIMER("Sleep timer", "Stop the music after a while", true),
    LYRICS_SYNC("Lyrics editing and timing", "Paste your own lyrics and tap along to time them", false),
    LYRICS_CARD("Lyrics card", "Share a picture with a few lines", false),
    KARAOKE("Karaoke screen", "Full-screen lyrics", false),
    LIVE_TEXT("Words from the song", "Picks out the words when no lyrics are found", false),
    VISUALIZER("Visualizer", "Animated picture to the music", false),
    CAR_MODE("Car mode", "Big buttons for the road", false),
    ALARM("Alarm", "Wake up to music", false),
    FOLDERS("Playlist folders", "Group playlists into folders in Library", false),
    GAPLESS("Gapless playback", "No pause between songs on albums and live sets", true),
    EVEN_LOUDNESS("Even loudness", "Every song plays at about the same volume", true),
    QUICK_START("Quick start", "Gets the app and the first song going faster", true),
    SMART_SHUFFLE("Smarter shuffle", "Spreads out artists and mixes in songs like your likes", true),
    QUICK_MENU("Quick actions menu", "Main actions as big buttons at the top of a song's menu", true),
    KEEP_PITCH("Keep pitch", "Changing the speed doesn't change the notes (Slowed and Nightcore keep their sound)", false),
}

fun Settings.has(f: Feature): Boolean = features[f.name] ?: f.default

fun Settings.with(f: Feature, on: Boolean): Settings = copy(features = features + (f.name to on))

/** Current value, for click handlers and other plain code. */
val Feature.enabled: Boolean get() = app.nocturne.AppGraph.instance.settings.value.has(this)

/** Same, recomposing when it's switched in Settings. */
@androidx.compose.runtime.Composable
fun Feature.on(): Boolean = app.nocturne.AppGraph.instance.settings.state.collectAsState().value.has(this)
