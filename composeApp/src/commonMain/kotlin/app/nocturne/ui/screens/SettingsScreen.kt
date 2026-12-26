package app.nocturne.ui.screens

import app.nocturne.data.suggestSources
import app.nocturne.data.suggests
import app.nocturne.data.primarySource
import app.nocturne.data.userMessage
import app.nocturne.data.isCancellation
import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BugReport
import app.nocturne.ui.components.BarLazyColumn
import app.nocturne.ui.demo
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.NotificationsActive
import app.nocturne.model.isOnline
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.roundToInt
import app.nocturne.ui.FloatingEdit
import app.nocturne.i18n.t
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Explicit
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.SmartButton
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.Window
import androidx.compose.material.icons.rounded.Speed
import app.nocturne.ui.kit.AlertDialog
import androidx.compose.material3.HorizontalDivider
import app.nocturne.ui.kit.Icon
import androidx.compose.material3.IconButton
import app.nocturne.ui.kit.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import app.nocturne.ui.kit.OutlinedTextField
import app.nocturne.ui.kit.RadioButton
import app.nocturne.ui.kit.Slider
import app.nocturne.ui.kit.Switch
import androidx.compose.material3.Text
import app.nocturne.ui.kit.TextButton
import app.nocturne.ui.kit.GroupedColumn
import app.nocturne.ui.kit.OptionHeader
import app.nocturne.ui.kit.LocalDesignStyle
import app.nocturne.ui.kit.optionRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.PlatformKind
import app.nocturne.data.has
import app.nocturne.data.hiddenAudio
import app.nocturne.data.with
import app.nocturne.data.DesignStyle
import app.nocturne.data.LyricsAlign
import app.nocturne.data.PlayerBackground
import app.nocturne.data.Settings
import app.nocturne.data.ThemeMode
import app.nocturne.data.WindowBackdrop
import app.nocturne.model.AudioQuality
import app.nocturne.model.Source
import app.nocturne.platformKind
import app.nocturne.ui.Screen
import app.nocturne.ui.components.SourceBadge
import app.nocturne.ui.components.DiscordPreview
import app.nocturne.DiscordPresence
import app.nocturne.ui.theme.AccentPresets
import kotlinx.coroutines.launch

@Composable
expect fun ShortcutSettings()

enum class SettingsCategory(val title: String, val summary: String, val icon: ImageVector) {
    ACCOUNTS("Accounts", "YouTube Music, Spotify, SoundCloud sign-in", Icons.Rounded.AccountCircle),
    CONTENT("Home & recommendations", "Menu, sources, region, what Home shows", Icons.Rounded.Public),
    DEVICES("Devices & sync", "Your phone, PC and iPhone in sync", Icons.Rounded.Devices),
    APPEARANCE("Appearance", "Theme, colors, player style", Icons.Rounded.Palette),
    PLAYER_LOOK("Player screen", "Background, seek bar, buttons", Icons.Rounded.Wallpaper),
    LISTS("Lists & gestures", "Song rows, badges, swipes", Icons.Rounded.Swipe),
    LANGUAGE("Language", "App language", Icons.Rounded.Language),
    PLAYER("Player & audio", "Quality, autoplay, queue", Icons.Rounded.PlayCircle),
    LYRICS("Lyrics", "Synced lyrics display", Icons.Rounded.Lyrics),
    FEATURES("Features", "Turn parts of the app on or off", Icons.Rounded.Tune),
    FLOATING("Floating player", "Always-on-top mini player", Icons.Rounded.PictureInPicture),
    SHORTCUTS("Keyboard shortcuts", "Customize hotkeys", Icons.Rounded.Keyboard),
    DISCORD("Discord", "Rich Presence — show what you're listening to", Icons.Rounded.SportsEsports),
    SPOTIFY("Spotify", "Spotify app (advanced)", Icons.Rounded.Key),
    STORAGE("Storage", "Cache and data", Icons.Rounded.Storage),
    PRIVACY("Privacy", "History and search", Icons.Rounded.Security),
    ABOUT("About", "Version and info", Icons.Rounded.Info),
}

@Composable
fun SettingsScreen(contentPadding: PaddingValues) {
    val nav = AppGraph.instance.navigator
    val ios = LocalDesignStyle.current == DesignStyle.GLASS
    val fluent = LocalDesignStyle.current == DesignStyle.WINDOWS
    if (LocalDesignStyle.current.dashboardPages) { CardSettings(contentPadding); return }
    if (LocalDesignStyle.current == DesignStyle.ARCH) { ConfigSettings(contentPadding); return }
    BarLazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            Text(t("Settings"), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 18.dp, top = 8.dp, bottom = 12.dp))
        }
        val desktopOnly = setOf(SettingsCategory.SHORTCUTS, SettingsCategory.DISCORD, SettingsCategory.FLOATING)
        val visible = SettingsCategory.entries.filter { it !in desktopOnly || platformKind == PlatformKind.DESKTOP }
        val groups = listOf(
            visible.filter { it in listOf(SettingsCategory.ACCOUNTS, SettingsCategory.CONTENT, SettingsCategory.DEVICES) },
            visible.filter { it in listOf(SettingsCategory.APPEARANCE, SettingsCategory.PLAYER_LOOK, SettingsCategory.LISTS, SettingsCategory.LANGUAGE) },
            visible.filter { it in listOf(SettingsCategory.PLAYER, SettingsCategory.LYRICS, SettingsCategory.FEATURES) },
            visible.filter { it in desktopOnly },
            visible.filter { it in listOf(SettingsCategory.STORAGE, SettingsCategory.PRIVACY, SettingsCategory.SPOTIFY, SettingsCategory.ABOUT) },
        ).filter { it.isNotEmpty() }
        items(groups) { group ->
            Column(
                Modifier.padding(horizontal = if (ios) 16.dp else 14.dp, vertical = 6.dp).clip(pxRound(if (ios) 22.dp else if (fluent) 8.dp else 26.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .then(if (fluent) Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, pxRound(8.dp)) else Modifier),
            ) {
                group.forEachIndexed { i, c ->
                    ListItem(
                        headlineContent = { Text(t(c.title), fontWeight = if (ios) FontWeight.Normal else FontWeight.Medium) },
                        supportingContent = { Text(t(c.summary), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = {
                            if (ios) IosBadge(c.icon, categoryColor(c))
                            else Box(Modifier.size(42.dp).clip(pxRound(14.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                                Icon(c.icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(22.dp))
                            }
                        },
                        trailingContent = { Chevron() },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.demo("settings_" + c.name) { nav.push(Screen.SettingsPage(c)) }.clickable { nav.push(Screen.SettingsPage(c)) }.padding(horizontal = if (ios) 0.dp else 4.dp, vertical = 2.dp),
                    )
                    if (i < group.lastIndex) {
                        if (ios) HorizontalDivider(Modifier.padding(start = 61.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        else HorizontalDivider(Modifier.padding(start = 76.dp, end = 20.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsPage(category: SettingsCategory, contentPadding: PaddingValues) {
    val graph = AppGraph.instance
    val s by graph.settings.state.collectAsState()
    val set: ((Settings) -> Settings) -> Unit = { graph.settings.update(it) }
    val desktop = platformKind == PlatformKind.DESKTOP

    BarLazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { graph.navigator.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                Text(t(category.title), style = MaterialTheme.typography.headlineSmall)
            }
        }
        item {
            val body: @Composable () -> Unit = {
                when (category) {
                    SettingsCategory.ACCOUNTS -> AccountsSettings()
                    SettingsCategory.LANGUAGE -> {
                        // native names, so anyone can find their language whatever the current one is
                        app.nocturne.i18n.I18n.languages.forEach { (code, name) ->
                            val label = if (code == "system") t(name) else name
                            Row(
                                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).selectable(s.uiLanguage == code) { set { it.copy(uiLanguage = code) } }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = s.uiLanguage == code, onClick = null)
                                Spacer(Modifier.size(14.dp))
                                Text(label, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                    SettingsCategory.DEVICES -> {
                        app.nocturne.ui.DevicesSettings()
                        Header("This device")
                        TextPref("Device name", app.nocturne.deviceName(), Icons.Rounded.Devices, s.deviceName) { v -> set { it.copy(deviceName = v.trim().take(40)) } }
                        Toggle("Allow remote control", "Your other devices can play, pause and take over playback here", Icons.Rounded.SettingsRemote, s.remoteControl) { v -> set { it.copy(remoteControl = v) } }
                        Header("Sync")
                        Toggle("Liked songs", null, Icons.Rounded.FavoriteBorder, s.syncLikes) { v -> set { it.copy(syncLikes = v) } }
                        Toggle("Playlists and saved albums", null, Icons.Rounded.LibraryMusic, s.syncPlaylists) { v -> set { it.copy(syncPlaylists = v) } }
                        Toggle("Listening history and stats", "Recommendations learn from every device", Icons.Rounded.History, s.syncHistory) { v -> set { it.copy(syncHistory = v) } }
                    }
                    SettingsCategory.SHORTCUTS -> ShortcutSettings()
                    SettingsCategory.FLOATING -> {
                        Toggle("Floating mini player", "Small always-on-top player on your screen", Icons.Rounded.PictureInPicture, s.floatingPlayer) { v -> set { it.copy(floatingPlayer = v) } }
                        if (app.nocturne.ui.PanelSupport.available) Choice("Show as", Icons.Rounded.PictureInPicture, s.floatingMode, listOf(0, 1), {
                            if (it == 0) "Floating window" else "Top panel"
                        }) { v -> set { it.copy(floatingMode = v, floatingPlayer = true) } }
                        Toggle("Desktop lyrics widget", "Cover and the current lyric line in a screen corner", Icons.Rounded.Lyrics, s.lyricsWidget) { v -> set { it.copy(lyricsWidget = v) } }
                        if (s.lyricsWidget) {
                            Choice("Widget corner", Icons.Rounded.OpenWith, s.lyricsWidgetCorner, listOf(0, 1, 2, 3), {
                                when (it) { 0 -> "Top left"; 1 -> "Top right"; 2 -> "Bottom left"; else -> "Bottom right" }
                            }) { v -> set { it.copy(lyricsWidgetCorner = v) } }
                            Toggle("Keep widget on top", null, Icons.Rounded.PictureInPicture, s.lyricsWidgetOnTop) { v -> set { it.copy(lyricsWidgetOnTop = v) } }
                        }
                        SliderPref("Size", { "${((it * 10).roundToInt() * 10)}%" }, s.floatingScale, 0.7f..1.6f, 8) { v -> set { it.copy(floatingScale = (v * 10).roundToInt() / 10f) } }
                        Choice("Style", Icons.Rounded.Palette, s.floatingStyle, listOf(0, 1), { if (it == 0) "Artwork colors" else "Subtle glass" }) { v -> set { it.copy(floatingStyle = v) } }
                        Choice("Orientation", Icons.Rounded.UnfoldMore, s.floatingVertical, listOf(false, true), { if (it) "Vertical" else "Horizontal" }) { v -> set { it.copy(floatingVertical = v) } }
                        if (!s.floatingVertical) Choice("Expands to", Icons.Rounded.UnfoldMore, s.floatingAnchor, listOf(0, 1, 2), { when (it) { 0 -> "Right"; 2 -> "Left"; else -> "Both sides" } }) { v -> set { it.copy(floatingAnchor = v) } }
                        Header("Position")
                        Action("Edit position", if (FloatingEdit.editing) "Drag the player, then press Done" else "Move the player anywhere on the screen", Icons.Rounded.OpenWith) {
                            set { it.copy(floatingPlayer = true) }
                            FloatingEdit.editing = true
                        }
                        Action("Reset position", "Top center of the screen", Icons.Rounded.Restore) { set { it.copy(floatingX = Int.MIN_VALUE, floatingY = Int.MIN_VALUE) } }
                        Header("Buttons")
                        listOf(
                            Triple("prev", "Previous", Icons.Rounded.SkipPrevious),
                            Triple("next", "Next", Icons.Rounded.SkipNext),
                            Triple("like", "Like", Icons.Rounded.FavoriteBorder),
                            Triple("dislike", "Not interested", Icons.Rounded.ThumbDown),
                            Triple("volume", "Volume", Icons.AutoMirrored.Rounded.VolumeUp),
                            Triple("seek", "Timeline", Icons.Rounded.LinearScale),
                            Triple("open", "Open Nocturne", Icons.AutoMirrored.Rounded.OpenInNew),
                        ).forEach { (key, label, icon) ->
                            Toggle(label, null, icon, key in s.floatingButtons) { v ->
                                set { it.copy(floatingButtons = if (v) it.floatingButtons + key else it.floatingButtons - key) }
                            }
                        }
                    }
                    SettingsCategory.DISCORD -> {
                        val player by graph.player.state.collectAsState()
                        Toggle("Discord Rich Presence", DiscordPresence.status.ifBlank { null }, Icons.Rounded.SportsEsports, s.discordRpc) { v -> set { it.copy(discordRpc = v) } }
                        TextPref("Application ID", "Built-in Nocturne app", Icons.Rounded.Key, s.discordAppId) { v -> set { it.copy(discordAppId = v.filter(Char::isDigit)) } }
                        Header("Preview")
                        DiscordPreview(s, player.current)
                        Header("Text")
                        Text(
                            t("Placeholders: %s", "{title} {artist} {album} {source} {app}"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 32.dp, vertical = 4.dp),
                        )
                        TextPref("First line", "{title}", Icons.Rounded.TextFields, s.discordDetails) { v -> set { it.copy(discordDetails = v) } }
                        TextPref("Second line", "{artist}", Icons.Rounded.TextFields, s.discordState) { v -> set { it.copy(discordState = v) } }
                        TextPref("Artwork tooltip", "{album}", Icons.Rounded.Image, s.discordLargeText) { v -> set { it.copy(discordLargeText = v) } }
                        TextPref("Source icon tooltip", "{source}", Icons.Rounded.Image, s.discordSmallText) { v -> set { it.copy(discordSmallText = v) } }
                        TextPref("Button text", "Listen on {source}", Icons.Rounded.SmartButton, s.discordButton) { v -> set { it.copy(discordButton = v) } }
                        Header("Display")
                        Choice("Activity type", Icons.Rounded.SportsEsports, s.discordActivityType, listOf(2, 0), { if (it == 2) "Listening to" else "Playing" }) { v -> set { it.copy(discordActivityType = v) } }
                        Choice("Status in member list", Icons.Rounded.TextFields, s.discordStatusDisplay, listOf(0, 2, 1), { when (it) { 0 -> "App name"; 2 -> "First line"; else -> "Second line" } }) { v -> set { it.copy(discordStatusDisplay = v) } }
                        Toggle("Show artwork", null, Icons.Rounded.Image, s.discordShowArtwork) { v -> set { it.copy(discordShowArtwork = v) } }
                        Toggle("Show source icon", "YouTube Music, Spotify or SoundCloud logo", Icons.Rounded.Image, s.discordShowSource) { v -> set { it.copy(discordShowSource = v) } }
                        Toggle("Show time", "Elapsed and remaining time", Icons.Rounded.Timer, s.discordShowTime) { v -> set { it.copy(discordShowTime = v) } }
                        Toggle("Show button", "Opens the song for your friends", Icons.Rounded.SmartButton, s.discordShowButton) { v -> set { it.copy(discordShowButton = v) } }
                        Toggle("Show while paused", null, Icons.Rounded.Pause, s.discordShowPaused) { v -> set { it.copy(discordShowPaused = v) } }
                        Action("Reset to defaults", null, Icons.Rounded.Restore) {
                            val d = Settings()
                            set {
                                it.copy(
                                    discordDetails = d.discordDetails, discordState = d.discordState, discordLargeText = d.discordLargeText,
                                    discordSmallText = d.discordSmallText, discordButton = d.discordButton, discordActivityType = d.discordActivityType,
                                    discordStatusDisplay = d.discordStatusDisplay, discordShowArtwork = true, discordShowSource = true,
                                    discordShowTime = true, discordShowButton = true, discordShowPaused = false,
                                )
                            }
                        }
                    }
                    SettingsCategory.APPEARANCE -> {
                        Header("Style")
                        if (s.christianUnlocked) {
                            // null stands for Christian Edition, first in the list
                            app.nocturne.ui.components.DesignGallery(s.designStyle.takeUnless { s.christian }, listOf(null) + DesignStyle.entries, { it?.label ?: t("Christian Edition") }, { app.nocturne.ui.components.designHint(it) }) { v ->
                                set { if (v == null) it.copy(christian = true, designStyle = app.nocturne.data.defaultDesignStyle()) else it.copy(christian = false, designStyle = v) }
                            }
                            if (s.christian) Choice("Christian theme", Icons.Rounded.Palette, s.christianTheme, app.nocturne.data.ChristianTheme.entries, { it.label }) { v -> set { it.copy(christianTheme = v) } }
                            if (s.christian) Choice("Startup sound", Icons.Rounded.MusicNote, s.christianChoir, listOf(false, true), { if (it) "Angel choir" else "“Glory to Jesus Christ”" }) { v -> set { it.copy(christianChoir = v) } }
                        } else app.nocturne.ui.components.DesignGallery(s.designStyle, DesignStyle.entries, { it?.label.orEmpty() }, { app.nocturne.ui.components.designHint(it) }) { v -> if (v != null) set { it.copy(designStyle = v) } }
                        Toggle("Pure black", "AMOLED-friendly dark theme", Icons.Rounded.Contrast, s.pureBlack) { v -> set { it.copy(pureBlack = v) } }
                        Choice("Theme", Icons.Rounded.DarkMode, s.themeMode, ThemeMode.entries, { it.label }) { v -> set { it.copy(themeMode = v) } }
                        Header("Colors")
                        // Apple has no system accent we can read: the toggle would only hide the picker
                        val dynSupported = remember { app.nocturne.platformKind == app.nocturne.PlatformKind.ANDROID || app.nocturne.ui.theme.platformAccentColor() != null }
                        // the song's colors by default in every design; system accent where the OS has one; or a picked color
                        val source = if (!s.dynamicColor) "custom" else if (s.colorSource == "system" && dynSupported) "system" else "artwork"
                        Choice("Accent color", Icons.Rounded.Palette, source, if (dynSupported) listOf("artwork", "system", "custom") else listOf("artwork", "custom"), {
                            when (it) { "artwork" -> "Playing song"; "system" -> if (desktop) "System accent" else "System (Material You)"; else -> "Custom" }
                        }) { v -> set { when (v) { "custom" -> it.copy(dynamicColor = false); else -> it.copy(dynamicColor = true, colorSource = v) } } }
                        if (source == "custom") AccentPicker(s.accentColor) { v -> set { it.copy(accentColor = v) } }
                        Choice("Color style", Icons.Rounded.Palette, s.colorStyle, listOf("TonalSpot", "Vibrant", "Expressive", "Fidelity", "Content", "Rainbow", "FruitSalad", "Neutral", "Monochrome"), {
                            when (it) { "TonalSpot" -> "Balanced"; "FruitSalad" -> "Fruit salad"; else -> it }
                        }) { v -> set { it.copy(colorStyle = v) } }
                        var painting by remember { mutableStateOf(false) }
                        Action("Custom colors", if (s.customColors.isEmpty()) "Background, blocks, borders, text…" else t("%s changed", s.customColors.size), Icons.Rounded.FormatColorFill, chevron = true) { painting = true }
                        if (painting) CustomColorsDialog { painting = false }
                        Header("App icon")
                        AppIconSettings(s, set)
                        Header("Text & background")
                        var fonts by remember { mutableStateOf(false) }
                        Action("Font", t(app.nocturne.ui.theme.FontPack.of(s.fontStyle).label), Icons.Rounded.FormatSize, chevron = true) { fonts = true }
                        if (fonts) FontPickerDialog(s.fontStyle, { fonts = false }) { v -> set { it.copy(fontStyle = v) } }
                        Toggle("Fluent icons", "Cleaner icon set from Windows 11", Icons.Rounded.Palette, s.fluentIcons) { v -> set { it.copy(fluentIcons = v) } }
                        AppBackgroundRow(s, set)
                        Header("Atmosphere")
                        Toggle("Startup animation", null, Icons.Rounded.AutoAwesome, s.startupIntro) { v -> set { it.copy(startupIntro = v) } }
                        Choice(
                            "Startup sound", Icons.Rounded.MusicNote,
                            if (!s.startupSound) "off" else if (s.santaSound) "santa" else "standard",
                            listOf("santa", "standard", "off"),
                            { when (it) { "santa" -> "Santa's laugh (winter icons)"; "standard" -> "Standard chime"; else -> "Off" } },
                        ) { v -> set { it.copy(startupSound = v != "off", santaSound = v == "santa") } }
                        Toggle("Seasonal effects", "Falling leaves in autumn, snow in winter, fresh leaves in spring, sun rays in summer", Icons.Rounded.AcUnit, s.seasonalEffects) { v -> set { it.copy(seasonalEffects = v) } }
                        Choice("Lighter effects", Icons.Rounded.Speed, s.lighterEffects, listOf(null, true, false), {
                            when (it) {
                                null -> if (app.nocturne.ui.Perf.weakDevice) "Auto (on for this device)" else "Auto (off for this device)"
                                true -> "On: less blur and motion"
                                false -> "Off"
                            }
                        }) { v -> set { it.copy(lighterEffects = v) } }
                        // desktop follows the monitor through vsync
                        if (!desktop) {
                            Choice("Refresh rate", Icons.Rounded.Speed, s.refreshRate, listOf(0, 60, 90, 120), { if (it == 0) "Auto" else "$it Hz" }) { v -> set { it.copy(refreshRate = v) } }
                        }
                        if (desktop) {
                            Header("Window")
                            Toggle("Frameless window", "Window buttons in a frosted capsule (Windows) · restart to apply", Icons.Rounded.Web, s.customTitleBar) { v -> set { it.copy(customTitleBar = v) } }
                            Toggle("Close to tray", "Closing the window keeps Nocturne playing in the tray", Icons.Rounded.Minimize, s.closeToTray) { v -> set { it.copy(closeToTray = v) } }
                            SliderPref("Interface scale", { "${((it * 10).roundToInt() * 10)}%  ·  Ctrl + / Ctrl −" }, s.uiScale, 0.6f..1.8f, 11) { v -> set { it.copy(uiScale = (v * 10).roundToInt() / 10f) } }
                            Choice("Window effect", Icons.Rounded.Window, s.windowBackdrop, WindowBackdrop.entries, { it.label }) { v -> set { it.copy(windowBackdrop = v) }; graph.toast(t("Restart Nocturne to apply the window effect")) }
                            app.nocturne.ui.WindowChrome.effectStatus?.let { st ->
                                Text(st, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 56.dp, end = 16.dp, bottom = 8.dp))
                            }
                        }
                    }
                    SettingsCategory.PLAYER_LOOK -> {
                        Choice("Player background", Icons.Rounded.Wallpaper, s.playerBackground, PlayerBackground.entries, { it.label }) { v -> set { it.copy(playerBackground = v) } }
                        if (s.playerBackground != PlayerBackground.SOLID) {
                            Toggle("Animated", "Slowly flowing colors over the background", Icons.Rounded.Animation, s.animatedBackground) { v -> set { it.copy(animatedBackground = v) } }
                        }
                        Choice("Seek bar", Icons.Rounded.Tune, s.seekBarStyle, app.nocturne.data.SeekBarStyle.entries, { it.label }) { v -> set { it.copy(seekBarStyle = v) } }
                        Toggle("Artwork-tinted player", "Theme the player with album colors", Icons.Rounded.Palette, s.playerArtworkTint) { v -> set { it.copy(playerArtworkTint = v) } }
                        SliderPref("Bottom buttons height", { "${((it * 10).roundToInt() * 10)}%" }, s.playerActionsHeight, 0.7f..1.8f, 10) { v -> set { it.copy(playerActionsHeight = (v * 10).roundToInt() / 10f) } }
                        SliderPref("Player button size", { "${((it * 10).roundToInt() * 10)}%" }, s.playerButtonScale, 0.6f..1.6f, 9) { v -> set { it.copy(playerButtonScale = (v * 10).roundToInt() / 10f) } }
                        Toggle("Panel under the buttons", "The card behind the player controls", Icons.Rounded.Tune, s.playerPanel) { v -> set { it.copy(playerPanel = v) } }
                        if (s.playerPanel) {
                            SliderPref("Panel opacity", { if (it < 0.05f) t("Off") else "${((it * 10).roundToInt() * 10)}%" }, s.playerPanelOpacity, 0f..2f, 19) { v -> set { it.copy(playerPanelOpacity = (v * 10).roundToInt() / 10f) } }
                            SliderPref("Panel size", { "${((it * 10).roundToInt() * 10)}%" }, s.playerPanelSize, 0.5f..1.5f, 9) { v -> set { it.copy(playerPanelSize = (v * 10).roundToInt() / 10f) } }
                        }
                    }
                    SettingsCategory.LISTS -> {
                        Toggle("Source badges", "Show YouTube Music / Spotify / SoundCloud icons", Icons.Rounded.Tune, s.showSourceBadges) { v -> set { it.copy(showSourceBadges = v) } }
                        Toggle("Compact lists", "Denser song rows", Icons.Rounded.FormatSize, s.compactLists) { v -> set { it.copy(compactLists = v) } }
                        Header("Swipe actions")
                        val swipes = app.nocturne.ui.components.SwipeAction.entries
                        Choice("Swipe right", Icons.Rounded.Swipe, app.nocturne.ui.components.SwipeAction.of(s.swipeRight), swipes, { it.label }) { v -> set { it.copy(swipeRight = v.id) } }
                        Choice("Swipe left", Icons.Rounded.Swipe, app.nocturne.ui.components.SwipeAction.of(s.swipeLeft), swipes, { it.label }) { v -> set { it.copy(swipeLeft = v.id) } }
                        Note(t("Remove works in playlists, Liked and the queue."))
                    }
                    SettingsCategory.CONTENT -> {
                        Header("Sources")
                        Source.entries.filter { it.isOnline }.forEach { src ->
                            Toggle(src.label, sourceSummary(src, s), null, src in s.enabledSources, leading = { SourceBadge(src, size = 28.dp) }) { v ->
                                set { it.copy(enabledSources = if (v) it.enabledSources + src else (it.enabledSources - src).ifEmpty { setOf(Source.YOUTUBE_MUSIC) }) }
                            }
                        }
                        Choice("Default search source", Icons.Rounded.Search, s.defaultSearchSource, s.enabledSources.toList(), { it.label }) { v -> set { it.copy(defaultSearchSource = v) } }
                        Header("Order on Home")
                        OrderList(app.nocturne.data.orderedSources(s.sourceOrder), { it.label }, { SourceBadge(it, size = 24.dp) }) { v ->
                            set { it.copy(sourceOrder = v) }
                            app.nocturne.ui.screens.invalidateHomeCache()
                        }
                        Header(if (app.nocturne.platformKind == app.nocturne.PlatformKind.DESKTOP) "Side menu" else "Bottom bar")
                        OrderList(app.nocturne.ui.NavPrefs.all, { t(app.nocturne.ui.NavPrefs.label(it)) }, { sc ->
                            app.nocturne.ui.NavPrefs.icon(sc)?.let { Icon(it, null, Modifier.size(22.dp)) }
                        }) { v -> set { it.copy(navOrder = v.map(app.nocturne.ui.NavPrefs::key)) } }
                        // phones: Library has no other door, and Search only lives on Home in Material/Pixel/Glass
                        val pc = app.nocturne.platformKind == app.nocturne.PlatformKind.DESKTOP
                        val searchOnHome = s.designStyle == DesignStyle.MATERIAL || s.designStyle == DesignStyle.PIXEL || s.designStyle == DesignStyle.GLASS
                        app.nocturne.ui.NavPrefs.all.filter { app.nocturne.ui.NavPrefs.key(it) !in s.hiddenAudio && it != app.nocturne.ui.Screen.Home && (pc || it != app.nocturne.ui.Screen.Library) && (pc || searchOnHome || it != app.nocturne.ui.Screen.Search || app.nocturne.ui.NavPrefs.key(it) in s.navHidden) }.forEach { sc ->
                            val k = app.nocturne.ui.NavPrefs.key(sc)
                            Toggle(t("Show %s", t(app.nocturne.ui.NavPrefs.label(sc))), null, app.nocturne.ui.NavPrefs.icon(sc), k !in s.navHidden) { v ->
                                set { it.copy(navHidden = if (v) it.navHidden - k else it.navHidden + k) }
                            }
                        }
                        Note(t("Home always stays. Hidden pages are still a search or a shortcut away."))
                        Header("Podcasts and radio")
                        Toggle("Show Podcasts", "Off: no Podcasts page, tab, Home row or car folder", Icons.Rounded.Podcasts, !s.hidePodcasts) { v -> set { it.copy(hidePodcasts = !v) } }
                        Toggle("Show Radio", "Off: no Radio page, tab, Home row or car folder", Icons.Rounded.Radio, !s.hideRadio) { v -> set { it.copy(hideRadio = !v) } }
                        Header("Suggestions from")
                        s.enabledSources.sortedBy { app.nocturne.data.orderedSources(s.sourceOrder).indexOf(it) }.forEach { src ->
                            val k = app.nocturne.data.HomeBlocks.sourceKey(src)
                            val on = k !in s.homeHidden
                            // the last one stays: suggestions need at least one service
                            val last = on && s.enabledSources.count { app.nocturne.data.HomeBlocks.sourceKey(it) !in s.homeHidden } == 1
                            Toggle(src.label, if (src == s.primarySource) t("Main · searched first") else null, null, on, leading = { SourceBadge(src, size = 28.dp) }) { v ->
                                if (!v && last) return@Toggle
                                set { it.copy(homeHidden = if (v) it.homeHidden - k else it.homeHidden + k) }
                            }
                        }
                        Note(t("Home, radio, autoplay, Smart Shuffle and recommendations only use the services that are on. Search still finds songs everywhere, the main service first."))
                        Header("On Home")
                        app.nocturne.data.HomeBlocks.all.filterNot { (k, _) -> (k == "podcasts" && s.hidePodcasts) || (k == "radio" && s.hideRadio) }.forEach { (k, label) ->
                            Toggle(label, null, null, k !in s.homeHidden) { v -> set { it.copy(homeHidden = if (v) it.homeHidden - k else it.homeHidden + k) } }
                        }
                        if (s.designStyle == DesignStyle.GLASS) Toggle("Mixes as a 3D deck", "Off: plain cards in a row", Icons.Rounded.ViewCarousel, s.mixDeck) { v -> set { it.copy(mixDeck = v) } }
                        Header("Liked songs")
                        Choice("Liked songs", Icons.Rounded.FavoriteBorder, s.platformLikes, listOf(true, false), {
                            if (it) "Sync with services" else "Only in Nocturne"
                        }) { v ->
                            set { it.copy(platformLikes = v) }
                            if (v) graph.scope.launch { runCatching { graph.syncLikes(force = true) } } else graph.library.dropPulledLikes()
                        }
                        Note(t(if (s.platformLikes) "Hearts go to YouTube Music, Spotify and SoundCloud, and their likes show up in Liked." else "Hearts stay in Nocturne's Liked tab. Your likes on the services stay there, under Library → Accounts."))
                        Header("Library tabs")
                        // switched-off tabs keep their place for when they come back
                        OrderList(app.nocturne.ui.screens.libraryTabs(s), { it.label }) { v ->
                            set { it.copy(libraryTabs = v.map { tab -> tab.name } + (app.nocturne.ui.screens.libraryTabs(it.libraryTabs) - v.toSet()).map { tab -> tab.name }) }
                        }
                        Note(t("The first tab opens when you go to Library."))
                        Header("Accounts tab")
                        fun hide(k: String, v: Boolean) = set { it.copy(accountsHidden = if (v) it.accountsHidden - k else it.accountsHidden + k) }
                        Toggle("Nocturne liked songs", null, null, "nocturne:liked" !in s.accountsHidden, leading = { app.nocturne.ui.NocturneLogo(Modifier.size(28.dp)) }) { v -> hide("nocturne:liked", v) }
                        Toggle("Nocturne playlists", null, null, "nocturne:playlists" !in s.accountsHidden, leading = { app.nocturne.ui.NocturneLogo(Modifier.size(28.dp)) }) { v -> hide("nocturne:playlists", v) }
                        Choice("Nocturne goes", Icons.Rounded.SwapVert, s.nocturneFirst, listOf(true, false), { if (it) "Above the services" else "Below the services" }) { v -> set { it.copy(nocturneFirst = v) } }
                        graph.enabledProviders().filter { it.isSignedIn }.forEach { p ->
                            Toggle(p.source.label, null, null, p.source.name !in s.accountsHidden, leading = { SourceBadge(p.source, size = 28.dp) }) { v -> hide(p.source.name, v) }
                        }
                        Header("Region")
                        TextPref("Content language", "e.g. en, uk, de", Icons.Rounded.Language, s.contentLanguage) { v -> set { it.copy(contentLanguage = v.trim().lowercase().take(5)) } }
                        TextPref("Content country", "Two-letter code, e.g. US, UA", Icons.Rounded.Public, s.contentCountry) { v -> set { it.copy(contentCountry = v.trim().uppercase().take(2)) } }
                        Header("Filters")
                        Toggle("Hide explicit content", null, Icons.Rounded.Explicit, s.hideExplicit) { v -> set { it.copy(hideExplicit = v) } }
                        Toggle("No Russian content", "Hides Russian songs and artists in search, recommendations and radio", Icons.Rounded.Block, s.noRussian) { v -> set { it.copy(noRussian = v) } }
                        Toggle("Search suggestions", null, Icons.Rounded.Search, s.searchSuggestions) { v -> set { it.copy(searchSuggestions = v) } }
                        Header("Notifications")
                        Toggle("New release alerts", "Notify when artists you follow release something", Icons.Rounded.NotificationsActive, s.releaseAlerts) { v -> set { it.copy(releaseAlerts = v) } }
                        Toggle("Messages and friend requests", "Notify about new messages and friend requests", Icons.AutoMirrored.Rounded.Chat, s.socialAlerts) { v -> set { it.copy(socialAlerts = v) } }
                    }
                    SettingsCategory.PLAYER -> {
                        Header("Audio")
                        Choice("Audio quality", Icons.Rounded.HighQuality, s.audioQuality, AudioQuality.entries, { it.label }) { v -> set { it.copy(audioQuality = v) } }
                        if (!desktop) {
                            Toggle("Skip silence", "Trim silent parts of tracks", Icons.Rounded.FastForward, s.skipSilence) { v -> set { it.copy(skipSilence = v) }; graph.player.applyAudioSettings() }
                        }
                        SliderPref("Seek step", { "${it.toInt()}s" }, s.seekStepSeconds.toFloat(), 5f..30f, 4) { v -> set { it.copy(seekStepSeconds = v.toInt()) } }
                        Toggle("Spotify songs in the Spotify app", "The original Spotify audio, with Premium", Icons.Rounded.PlayCircle, s.spotifyConnect) { v -> set { it.copy(spotifyConnect = v) } }
                        Note(t(if (s.spotifyConnect) "Nocturne steers the Spotify app open on this device: the real Spotify recording plays there. Equalizer and effects don't apply to it. Without Premium or the app, the same recording plays from YouTube Music." else "Spotify songs play as the same recording from YouTube Music."))
                        Header("Queue")
                        Toggle("Autoplay", "Keep playing similar songs when the queue ends", Icons.Rounded.Radio, s.autoplayRadio) { v -> set { it.copy(autoplayRadio = v) } }
                        Toggle("Remember queue", "Restore the last queue on launch", Icons.Rounded.Restore, s.persistQueue) { v -> set { it.copy(persistQueue = v) } }
                        Toggle("Resume playback on launch", null, Icons.Rounded.PlayCircle, s.resumeOnStart) { v -> set { it.copy(resumeOnStart = v) } }
                        if (!desktop) {
                            Toggle("Stop when app is swiped away", null, Icons.Rounded.Delete, s.stopOnTaskRemoved) { v -> set { it.copy(stopOnTaskRemoved = v) } }
                        }
                    }
                    SettingsCategory.LYRICS -> {
                        Toggle("Show lyrics button", "Synced lyrics from LRCLIB", Icons.Rounded.Lyrics, s.showLyrics) { v -> set { it.copy(showLyrics = v) } }
                        SliderPref("Text size", { "${it.toInt()}sp" }, s.lyricsTextSize.toFloat(), 16f..40f, 11) { v -> set { it.copy(lyricsTextSize = v.toInt()) } }
                        Choice("Alignment", Icons.Rounded.FormatSize, s.lyricsAlign, LyricsAlign.entries, { it.label }) { v -> set { it.copy(lyricsAlign = v) } }
                        Header("Timing")
                        SliderPref("Lyrics offset", { offsetLabel((it / 50).roundToInt() * 50) }, s.lyricsOffsetMs.toFloat(), -1000f..1000f, 39) { v -> set { it.copy(lyricsOffsetMs = (v / 50).roundToInt() * 50) } }
                        SliderPref("Bluetooth headphones delay", { "${(it / 25).roundToInt() * 25} ms" }, s.bluetoothDelayMs.toFloat(), 0f..500f, 19) { v -> set { it.copy(bluetoothDelayMs = (v / 25).roundToInt() * 25) } }
                        Note(t("Lyrics run early or late? Move the offset. The Bluetooth delay is added only while headphones or a speaker are connected over Bluetooth."))
                    }
                    SettingsCategory.FEATURES -> {
                        for ((head, on) in listOf("Always on" to true, "Extras" to false)) {
                            Header(head)
                            app.nocturne.data.Feature.entries.filter { it.default == on }.forEach { f ->
                                Toggle(f.title, f.summary, null, s.has(f)) { v -> set { it.with(f, v) } }
                            }
                        }
                    }
                    SettingsCategory.SPOTIFY -> {
                        Text(
                            t("Spotify uses the official Web API. Sign in under Accounts — Nocturne uses Spotify's PKCE sign-in, so only a Client ID is needed. To use your own Spotify app, create one at developer.spotify.com, add the redirect URIs nocturne://spotify-callback and http://127.0.0.1:43821/callback, and paste its Client ID here. Audio is matched and streamed from YouTube Music."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                        )
                        TextPref("Client ID", null, Icons.Rounded.Key, s.spotifyClientId) { v -> set { it.copy(spotifyClientId = v.trim()) } }
                        TextPref("Client secret (optional, search without sign-in)", null, Icons.Rounded.Security, s.spotifyClientSecret, secret = true) { v -> set { it.copy(spotifyClientSecret = v.trim()) } }
                        val uri = LocalUriHandler.current
                        Action("Open Spotify developer dashboard", null, Icons.AutoMirrored.Rounded.OpenInNew) { uri.openUri("https://developer.spotify.com/dashboard") }
                    }
                    SettingsCategory.STORAGE -> {
                        if (!desktop) {
                            SliderPref("Audio cache", { t("%s MB (applies after restart)", (it / 128).toInt() * 128) }, s.cacheSizeMb.toFloat(), 128f..4096f, 30) { v -> set { it.copy(cacheSizeMb = (v / 128).toInt() * 128) } }
                        }
                        val ctx = coil3.compose.LocalPlatformContext.current
                        val cacheScope = androidx.compose.runtime.rememberCoroutineScope()
                        var cacheInfo by remember { mutableStateOf<String?>(null) }
                        Action("Clear cache", cacheInfo ?: "Cached images, audio and videos", Icons.Rounded.CleaningServices) {
                            cacheInfo = t("Cleaning…")
                            cacheScope.launch {
                                val freed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                    val loader = coil3.SingletonImageLoader.get(ctx)
                                    val img = loader.diskCache?.size ?: 0L
                                    loader.diskCache?.clear()
                                    loader.memoryCache?.clear()
                                    img + runCatching { graph.engine.clearCache() }.getOrDefault(0L)
                                }
                                graph.clearMemoryCaches()
                                cacheInfo = t("Freed %s MB", (freed / (1024 * 1024)).toString())
                            }
                        }
                        if (desktop) {
                            TextPref("Music folders", "Your Music folder", Icons.Rounded.Storage, s.localFolders.joinToString("; ")) { v ->
                                set { it.copy(localFolders = v.split(";").map { f -> f.trim() }.filter { f -> f.isNotEmpty() }) }
                            }
                        }
                        Choice("Download quality", Icons.Rounded.HighQuality, s.downloadQuality, AudioQuality.entries, { it.label }) { v -> set { it.copy(downloadQuality = v) } }
                        Toggle("Auto-download liked songs", "Keeps everything you like playable offline", Icons.Rounded.Storage, s.autoDownload) { v -> set { it.copy(autoDownload = v) } }
                        if (s.autoDownload) {
                            Toggle("Smart playlists too", null, Icons.Rounded.Storage, s.autoDownloadSmart) { v -> set { it.copy(autoDownloadSmart = v) } }
                            Toggle("Only on Wi-Fi", "Never use mobile data for this", Icons.Rounded.Storage, s.autoDownloadWifiOnly) { v -> set { it.copy(autoDownloadWifiOnly = v) } }
                        }
                        val dlItems by graph.downloads.items.collectAsState()
                        Action("Downloads", t("%s songs · %s MB", dlItems.size, (dlItems.values.sumOf { it.bytes } / (1024 * 1024)).toString()), Icons.Rounded.Storage) { graph.navigator.selectTab(app.nocturne.ui.Screen.Library) }
                        if (desktop) Locations(dlItems.size)
                        Header("Reset")
                        Action("Reset all settings", null, Icons.Rounded.Restore) { app.nocturne.ui.Confirm.ask("Reset all settings?", "Every setting goes back to how it was at install. Your library stays.", "Reset") { graph.settings.reset() } }
                    }
                    SettingsCategory.PRIVACY -> {
                        Toggle("Pause listening history", null, Icons.Rounded.History, s.pauseHistory) { v -> set { it.copy(pauseHistory = v) } }
                        Toggle("Pause search history", null, Icons.Rounded.Search, s.pauseSearchHistory) { v -> set { it.copy(pauseSearchHistory = v) } }
                        val lib by graph.library.state.collectAsState()
                        Action("Reset “Not interested”", t("%s hidden songs", lib.notInterested.size), Icons.Rounded.Restore) { graph.library.clearNotInterested() }
                        Action("Clear listening history", null, Icons.Rounded.History) { app.nocturne.ui.Confirm.ask("Clear listening history?", "Stats, Recap and recommendations based on it will start from zero.", "Clear") { graph.library.clearHistory() } }
                        Action("Clear search history", null, Icons.Rounded.Search) { graph.library.clearSearchHistory() }
                    }
                    SettingsCategory.ABOUT -> {
                        val uri = LocalUriHandler.current
                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            app.nocturne.ui.NocturneLogo(Modifier.size(96.dp))
                            Spacer(Modifier.height(12.dp))
                            Text(t("Nocturne"), style = MaterialTheme.typography.headlineSmall)
                            Text(t("Version %s", app.nocturne.BuildInfo.VERSION), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Source.entries.filter { it.isOnline }.forEach { SourceBadge(it, size = 22.dp) } }
                        }
                        Credits()
                        val scope = androidx.compose.runtime.rememberCoroutineScope()
                        var checkResult by remember { mutableStateOf<String?>(null) }
                        Action("Check for updates", checkResult ?: "Look for a newer version on GitHub", Icons.Rounded.SystemUpdate) {
                            checkResult = "Checking…"
                            scope.launch {
                                checkResult = runCatching { graph.updater.check(manual = true) }
                                    .fold({ if (it == null) "You're on the latest version" else t("Version %s is available", it.version) }, {
                                        if (it.isCancellation()) throw it
                                        t("Check failed: %s", app.nocturne.data.NetErrors.message(it))
                                    })
                            }
                        }
                        var history by remember { mutableStateOf(false) }
                        Action("Update history", "What changed in the last 5 versions", Icons.Rounded.History) { history = true }
                        if (history) app.nocturne.ui.ChangelogDialog { history = false }
                        Toggle("Check for updates automatically", null, Icons.Rounded.Restore, s.autoCheckUpdates) { v -> set { it.copy(autoCheckUpdates = v) } }
                        Header("Community")
                        Action("Telegram channel", "t.me/nocturne_mus", Icons.AutoMirrored.Rounded.Send) { uri.openUri("https://t.me/nocturne_mus") }
                        var reporting by remember { mutableStateOf(false) }
                        Action("Report a bug", "Tell us what went wrong", Icons.Rounded.BugReport) { reporting = true }
                        if (reporting) ReportDialog(null) { reporting = false }
                        Toggle("Offer to report errors", "When something breaks, ask to send a report with the recent log", Icons.Rounded.BugReport, s.offerErrorReports) { v -> set { it.copy(offerErrorReports = v) } }
                        Header("Credits")
                        Action("Source code", "github.com/lenny-akumu/nocturne", Icons.Rounded.Code) { uri.openUri("https://github.com/lenny-akumu/nocturne") }
                        Action("Lyrics by LRCLIB", "lrclib.net", Icons.Rounded.Lyrics) { uri.openUri("https://lrclib.net") }
                        Action("Stream extraction by NewPipe Extractor", null, Icons.Rounded.Code) { uri.openUri("https://github.com/TeamNewPipe/NewPipeExtractor") }
                    }
                }
            }
            GroupedColumn(Modifier.padding(top = 4.dp, bottom = 16.dp), segmented = true, content = body)
        }
    }
}

private fun sourceSummary(src: Source, s: Settings) = when (src) {
    Source.YOUTUBE_MUSIC -> "Home feed, search, radio and streaming"
    Source.SOUNDCLOUD -> "Tracks, sets and artists"
    Source.LOCAL -> "Music stored on this device"
    Source.APPLE_MUSIC, Source.DEEZER -> "Public catalog, no sign-in. Full songs via YouTube Music, else a 30-second preview"
    Source.SPOTIFY -> if (!AppGraph.instance.spotify.isConfigured) "Connect Spotify in Settings → Accounts" else "Catalog via Web API, audio via YouTube Music"
}

@Composable
private fun Header(text: String) = OptionHeader(t(text))

@Composable
private fun Locations(downloads: Int) {
    val graph = AppGraph.instance
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var askDownloads by remember { mutableStateOf<String?>(null) }
    var askApp by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    val installDir = remember { app.nocturne.data.appInstallDir() }
    Action("Downloads folder", status ?: app.nocturne.data.downloadsDir(), Icons.Rounded.FolderOpen) {
        app.nocturne.data.pickFolder(t("Downloads folder"))?.let { askDownloads = it }
    }
    if (installDir != null) {
        Action("App location", installDir, Icons.Rounded.Computer) {
            app.nocturne.data.pickFolder(t("App location"))?.let { askApp = it }
        }
    }
    askDownloads?.let { dir ->
        AlertDialog(
            onDismissRequest = { askDownloads = null },
            title = { Text(t("Move downloads?")) },
            text = { Text(t("New downloads will be saved to %s.", dir) + if (downloads > 0) "\n\n" + t("%s downloaded songs will be moved there.", downloads) else "") },
            confirmButton = {
                TextButton(onClick = {
                    askDownloads = null
                    graph.settings.update { it.copy(downloadFolder = dir) }
                    if (downloads > 0) scope.launch {
                        val n = graph.downloads.moveAll(dir) { i, total -> status = t("Moving %s / %s…", i, total) }
                        status = null
                        graph.toast(t("Moved %s songs", n))
                    }
                }) { Text(t("Move")) }
            },
            dismissButton = { TextButton(onClick = { askDownloads = null }) { Text(t("Cancel")) } },
        )
    }
    askApp?.let { dir ->
        var busy by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { if (busy == null) askApp = null },
            title = { Text(t("Move Nocturne?")) },
            text = { Text(busy ?: t("Nocturne will reinstall itself into %s and restart. Your library, settings and downloads stay as they are.", dir)) },
            confirmButton = {
                TextButton(enabled = busy == null, onClick = {
                    busy = t("Preparing…")
                    scope.launch {
                        runCatching { app.nocturne.data.relocateApp(dir) { busy = it } }
                            .onFailure { e -> busy = null; askApp = null; if (!e.isCancellation()) graph.toast(e.userMessage() ?: t("Couldn't move the app")) }
                    }
                }) { Text(t("Move and restart")) }
            },
            dismissButton = { TextButton(enabled = busy == null, onClick = { askApp = null }) { Text(t("Cancel")) } },
        )
    }
}

@Composable
private fun AppBackgroundRow(s: Settings, set: ((Settings) -> Settings) -> Unit) {
    val bg by app.nocturne.data.AppBackground.state.collectAsState()
    val pick = app.nocturne.ui.rememberImagePicker(large = true) { app.nocturne.data.AppBackground.set(it) }
    Action("App background", if (bg == null) "Pick an image or a GIF" else t("Custom image · tap to change"), Icons.Rounded.Wallpaper) { pick() }
    if (bg != null) {
        var editing by remember { mutableStateOf(false) }
        Action("Position and size", "Choose which part of the image shows", Icons.Rounded.Crop) { editing = true }
        if (editing) bg?.let { app.nocturne.ui.BackgroundCropDialog(it) { editing = false } }
        SliderPref("Background blur", { "${it.roundToInt()} dp" }, s.backgroundBlur, 0f..40f, 39) { v -> set { it.copy(backgroundBlur = v) } }
        Action("Remove background", null, Icons.Rounded.DeleteOutline) { app.nocturne.data.AppBackground.clear() }
    }
}

private val credits = listOf(
    "Developer" to listOf("Lenny" to "581182871969071115"),
    "Ideas & tests" to listOf("birtoy" to "1221049274222252085", "redmonkeyyyyy" to "449816910733901834", "markoone" to "714838194918785054", "hotik58ar" to "687439325528457254"),
)

@Composable
private fun Credits() {
    val uri = LocalUriHandler.current
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(pxRound(20.dp)).background(cs.surfaceContainerHigh).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        credits.forEach { (role, people) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t(role) + ":", style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant, modifier = Modifier.padding(end = 10.dp))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    people.forEach { (nick, id) ->
                        Row(
                            Modifier.clip(pxCircle).background(Color(0x295865F2)).clickable { uri.openUri("https://discord.com/users/$id") }
                                .padding(start = 8.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(app.nocturne.ui.icons.DiscordIcon, "Discord", Modifier.size(16.dp), tint = Color(0xFF5865F2))
                            Spacer(Modifier.width(6.dp))
                            Text(nick, style = MaterialTheme.typography.labelLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp))

@Composable
private fun <T> OrderList(items: List<T>, label: (T) -> String, leading: (@Composable (T) -> Unit)? = null, onChange: (List<T>) -> Unit) {
    fun move(i: Int, by: Int) = onChange(items.toMutableList().apply { add(i + by, removeAt(i)) })
    items.forEachIndexed { i, item ->
        ListItem(
            headlineContent = { Text(t(label(item))) },
            leadingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(20.dp))
                    leading?.invoke(item)
                }
            },
            trailingContent = {
                Row {
                    IconButton(onClick = { move(i, -1) }, enabled = i > 0) { Icon(Icons.Rounded.KeyboardArrowUp, t("Move up")) }
                    IconButton(onClick = { move(i, 1) }, enabled = i < items.lastIndex) { Icon(Icons.Rounded.KeyboardArrowDown, t("Move down")) }
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = rowModifier(true),
        )
    }
}

@Composable
private fun Toggle(title: String, summary: String?, icon: ImageVector?, checked: Boolean, leading: (@Composable () -> Unit)? = null, onChange: (Boolean) -> Unit) {
    val ios = LocalDesignStyle.current == DesignStyle.GLASS
    ListItem(
        headlineContent = { Text(t(title)) },
        supportingContent = summary?.let { { Text(t(it)) } },
        leadingContent = leading ?: icon?.let { { if (ios) IosBadge(it, badgeColor(title)) else Icon(it, null) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = rowModifier(leading != null || icon != null).clickable { onChange(!checked) },
    )
}

@Composable
private fun Action(title: String, summary: String?, icon: ImageVector, chevron: Boolean = false, onClick: () -> Unit) {
    val ios = LocalDesignStyle.current == DesignStyle.GLASS
    ListItem(
        headlineContent = { Text(t(title)) },
        supportingContent = summary?.let { { Text(t(it)) } },
        leadingContent = { if (ios) IosBadge(icon, badgeColor(title)) else Icon(icon, null) },
        trailingContent = if (ios && chevron) { { Chevron() } } else null,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = rowModifier(true).demo(title, onClick).clickable(onClick = onClick),
    )
}

// Every option row sits in a grouped container; [leading] = has an icon (separator inset).
private fun rowModifier(leading: Boolean): Modifier = Modifier.optionRow(if (leading) 61.dp else 16.dp)

@Composable
private fun Chevron() {
    val ios = LocalDesignStyle.current == DesignStyle.GLASS
    Icon(
        Icons.AutoMirrored.Rounded.KeyboardArrowRight, null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (ios) 0.7f else 1f),
    )
}

// iOS Settings-style rounded icon tile.
@Composable
private fun IosBadge(icon: ImageVector, color: Color) {
    Box(Modifier.size(29.dp).clip(pxRound(7.dp)).background(color), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(19.dp))
    }
}

private val IosBadgeColors = listOf(
    Color(0xFF007AFF), Color(0xFF34C759), Color(0xFFFF9500), Color(0xFFFF3B30), Color(0xFF5856D6),
    Color(0xFFAF52DE), Color(0xFFFF2D55), Color(0xFF32ADE6), Color(0xFF8E8E93), Color(0xFF00C7BE),
)

private fun badgeColor(key: String) = IosBadgeColors[(key.hashCode() and 0x7fffffff) % IosBadgeColors.size]

private fun categoryColor(c: SettingsCategory) = when (c) {
    SettingsCategory.ACCOUNTS -> Color(0xFF007AFF)
    SettingsCategory.LANGUAGE -> Color(0xFF5856D6)
    SettingsCategory.DEVICES -> Color(0xFF34C759)
    SettingsCategory.APPEARANCE -> Color(0xFF5856D6)
    SettingsCategory.PLAYER_LOOK -> Color(0xFFAF52DE)
    SettingsCategory.LISTS -> Color(0xFF30B0C7)
    SettingsCategory.CONTENT -> Color(0xFF34C759)
    SettingsCategory.PLAYER -> Color(0xFFFA2D48)
    SettingsCategory.LYRICS -> Color(0xFFFF2D55)
    SettingsCategory.FEATURES -> Color(0xFFFF9500)
    SettingsCategory.FLOATING -> Color(0xFF32ADE6)
    SettingsCategory.SHORTCUTS -> Color(0xFF8E8E93)
    SettingsCategory.DISCORD -> Color(0xFF5865F2)
    SettingsCategory.SPOTIFY -> Color(0xFF1DB954)
    SettingsCategory.STORAGE -> Color(0xFF8E8E93)
    SettingsCategory.PRIVACY -> Color(0xFF007AFF)
    SettingsCategory.ABOUT -> Color(0xFF8E8E93)
}

@Composable
private fun <T> Choice(title: String, icon: ImageVector, value: T, options: List<T>, label: (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Action(title, t(label(value)), icon, chevron = true) { open = true }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(t(title)) },
            text = {
                Column {
                    options.forEach { o ->
                        Row(
                            Modifier.fillMaxWidth().demo("opt_" + label(o)) { onSelect(o); open = false }.clip(MaterialTheme.shapes.small).selectable(o == value) { onSelect(o); open = false }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = o == value, onClick = null)
                            Spacer(Modifier.size(12.dp))
                            Text(t(label(o)))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(t("Close")) } },
        )
    }
}

@Composable
private fun TextPref(title: String, hint: String?, icon: ImageVector, value: String, secret: Boolean = false, onSave: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shown = when {
        value.isBlank() -> hint ?: "Not set"
        secret -> "•".repeat(minOf(value.length, 16))
        else -> value
    }
    Action(title, shown, icon, chevron = true) { open = true }
    if (open) {
        var text by remember { mutableStateOf(value) }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(t(title)) },
            text = {
                OutlinedTextField(
                    text, { text = it }, singleLine = true, placeholder = hint?.let { { Text(t(it)) } },
                    visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text),
                )
            },
            confirmButton = { TextButton(onClick = { onSave(text); open = false }) { Text(t("Save")) } },
            dismissButton = { TextButton(onClick = { open = false }) { Text(t("Cancel")) } },
        )
    }
}

@Composable
private fun SliderPref(title: String, valueLabel: @Composable (Float) -> String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit) {
    var local by remember(value) { mutableFloatStateOf(value) }
    Column(rowModifier(false).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row {
            Text(t(title), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(valueLabel(local), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = local, onValueChange = { local = it }, onValueChangeFinished = { onChange(local) }, valueRange = range, steps = steps)
    }
}

@Composable
private fun AccentPicker(selected: Long, onSelect: (Long) -> Unit) {
    val ios = LocalDesignStyle.current == DesignStyle.GLASS
    FlowRow(rowModifier(false).padding(horizontal = 16.dp, vertical = if (ios) 14.dp else 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AccentPresets.forEach { c ->
            Box(
                // ring as a filled circle behind, not a border: borders stripe the pixel circle
                Modifier.size(44.dp).clip(pxCircle)
                    .then(if (c == selected) Modifier.background(MaterialTheme.colorScheme.onSurface).padding(3.dp).clip(pxCircle) else Modifier)
                    .background(Color(c))
                    .clickable { onSelect(c) },
                contentAlignment = Alignment.Center,
            ) { if (c == selected) Icon(Icons.Rounded.Check, null, tint = Color.White) }
        }
    }
}

private fun offsetLabel(ms: Int) = when {
    ms == 0 -> t("No shift")
    ms > 0 -> t("%s ms earlier", ms)
    else -> t("%s ms later", -ms)
}
