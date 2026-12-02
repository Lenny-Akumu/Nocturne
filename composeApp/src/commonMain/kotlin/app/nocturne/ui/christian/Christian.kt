package app.nocturne.ui.christian

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nocturne.data.ChristianTheme
import app.nocturne.data.IconBackground
import app.nocturne.data.Settings
import app.nocturne.i18n.I18n
import app.nocturne.i18n.t

/** Christian Edition: unlocked once (by the Jesus Edition installer), then a look that can be switched on in Appearance. */
object Christian {
    var active by mutableStateOf(false)
    var theme by mutableStateOf(ChristianTheme.CATHEDRAL)
    var choir = false

    fun sync(s: Settings) {
        active = s.christianUnlocked && s.christian
        theme = s.christianTheme
        choir = s.christianChoir
    }

    fun unlocked(s: Settings, now: Long): Settings = if (s.christianUnlocked) s else s.copy(
        christianUnlocked = true, christian = true, christianTheme = ChristianTheme.CATHEDRAL, christianSince = now,
        designStyle = app.nocturne.data.defaultDesignStyle(),
    )

    fun word(s: String): String? = if (!active) null else (if (I18n.lang == "uk") UK else EN)[s]

    private val UK = mapOf(
        "Home" to "Храм", "Search" to "Шукайте", "Podcasts" to "Проповіді", "Settings" to "Заповіді",
        "Search songs, artists" to "Шукайте — і знайдете (Мт 7:7)",
        "Recommended for you" to "Послано згори", "Your top tracks" to "Твої псалми", "Listen again" to "Воскресити знову",
        "Liked songs" to "Благословенне", "Liked" to "Благословенне", "Like" to "Амінь", "Remove from liked" to "Зняти благословення",
        "Up next" to "Шлях", "Queue" to "Шлях", "Lyrics" to "Слова",
        "Good morning" to "Благословенного ранку 🙏", "Good afternoon" to "Благословенного дня 🙏",
        "Good evening" to "Благословенного вечора 🙏", "Good night" to "Тихої ночі 🕯",
        "Your mixes" to "Твої молитовні мікси", "Moods" to "Стан душі", "Listen together" to "Слухати громадою",
        "Nothing found" to "Не знайдено. Молись і шукай далі", "Now playing" to "Зараз звучить",
        "Achievements" to "Чудеса", "Stats" to "Літопис", "Time capsule" to "Книга Буття", "Recently played" to "Нещодавні молитви",
    )
    private val EN = mapOf(
        "Home" to "Temple", "Search" to "Seek", "Podcasts" to "Sermons", "Settings" to "Commandments",
        "Search songs, artists" to "Seek and ye shall find (Mt 7:7)",
        "Recommended for you" to "Sent from above", "Your top tracks" to "Your psalms", "Listen again" to "Resurrect again",
        "Liked songs" to "Blessed", "Liked" to "Blessed", "Like" to "Amen", "Remove from liked" to "Remove the blessing",
        "Up next" to "The path", "Queue" to "The path", "Lyrics" to "The Word",
        "Good morning" to "Blessed morning 🙏", "Good afternoon" to "Blessed afternoon 🙏",
        "Good evening" to "Blessed evening 🙏", "Good night" to "Silent night 🕯",
        "Your mixes" to "Your prayer mixes", "Moods" to "State of the soul", "Listen together" to "Listen as a congregation",
        "Nothing found" to "Nothing found. Pray and seek on", "Now playing" to "Now sounding",
        "Achievements" to "Miracles", "Stats" to "Chronicles", "Time capsule" to "Genesis", "Recently played" to "Recent prayers",
    )
}

class ChristianPalette(
    val dark: Boolean, val bg: Color, val fg: Color, val mut: Color, val side: Color, val card: Color,
    val acc: Color, val onAcc: Color, val verse: List<Color>, val glow: Color,
)

fun ChristianTheme.palette(): ChristianPalette = when (this) {
    ChristianTheme.HEAVEN -> ChristianPalette(false, Color(0xFFFBF7EE), Color(0xFF2A2216), Color(0xFF8A7B62), Color(0xFFF3ECDC), Color(0xFFFFFDF8),
        Color(0xFFC08A1E), Color.White, listOf(Color(0xFFFFF3D1), Color(0xFFFFFAF0)), Color(0xFFFFDC8C))
    ChristianTheme.CATHEDRAL -> ChristianPalette(true, Color(0xFF0E1330), Color(0xFFF2EAD6), Color(0xFF9AA0C0), Color(0xFF0A0F27), Color(0xFF181D3A),
        Color(0xFFE8B74A), Color(0xFF1A1300), listOf(Color(0xFF3A2A7A), Color(0xFF1E3E6E), Color(0xFF5E2236)), Color(0xFFE8B74A))
    ChristianTheme.ICON -> ChristianPalette(true, Color(0xFF3A0A0A), Color(0xFFF6E3B4), Color(0xFFC79D7A), Color(0xFF2C0707), Color(0xFF451410),
        Color(0xFFE6B450), Color(0xFF3A0A0A), listOf(Color(0xFF6B1616), Color(0xFF4A0D0D)), Color(0xFFE6B450))
    ChristianTheme.CALVARY -> ChristianPalette(true, Color(0xFF1C0D26), Color(0xFFFDE9D6), Color(0xFFC9A3B5), Color(0xFF170A20), Color(0xFF2A1834),
        Color(0xFFFF8A3D), Color(0xFF2A0F00), listOf(Color(0xFF4A1A52), Color(0xFF9A3E2A)), Color(0xFFFF783C))
    ChristianTheme.MINIMAL -> ChristianPalette(true, Color(0xFF0D0D0D), Color(0xFFF4F4F4), Color(0xFF8D8D8D), Color(0xFF0A0A0A), Color(0xFF161616),
        Color(0xFFD4AF37), Color(0xFF111111), listOf(Color(0xFF141414), Color(0xFF141414)), Color(0xFFD4AF37))
}

fun christianColorScheme(theme: ChristianTheme): ColorScheme {
    val p = theme.palette()
    val base = if (p.dark) darkColorScheme() else lightColorScheme()
    val high = lerp(p.card, p.fg, 0.06f)
    val highest = lerp(p.card, p.fg, 0.11f)
    val tint = lerp(p.card, p.acc, if (p.dark) 0.22f else 0.16f)
    val error = if (p.dark) Color(0xFFFF99A4) else Color(0xFFC42B1C)
    return base.copy(
        primary = p.acc, onPrimary = p.onAcc, primaryContainer = tint, onPrimaryContainer = p.fg, inversePrimary = p.acc,
        secondary = p.acc, onSecondary = p.onAcc, secondaryContainer = tint, onSecondaryContainer = p.fg,
        tertiary = p.acc, onTertiary = p.onAcc, tertiaryContainer = tint, onTertiaryContainer = p.fg,
        background = p.bg, onBackground = p.fg, surface = p.bg, onSurface = p.fg,
        surfaceVariant = highest, onSurfaceVariant = p.mut, surfaceTint = Color.Transparent,
        inverseSurface = p.fg, inverseOnSurface = p.bg,
        error = error, onError = if (p.dark) Color.Black else Color.White, errorContainer = lerp(p.card, error, 0.18f), onErrorContainer = error,
        outline = lerp(p.bg, p.fg, 0.2f), outlineVariant = lerp(p.bg, p.fg, 0.09f), scrim = Color.Black,
        surfaceBright = high, surfaceDim = p.side,
        surfaceContainerLowest = p.side, surfaceContainerLow = p.card, surfaceContainer = p.card,
        surfaceContainerHigh = high, surfaceContainerHighest = highest,
    )
}

/** Headings in a serif, like a printed Bible. */
fun androidx.compose.material3.Typography.christianSerif(): androidx.compose.material3.Typography {
    val serif = FontFamily.Serif
    return copy(
        displayLarge = displayLarge.copy(fontFamily = serif, fontWeight = FontWeight.Bold),
        displayMedium = displayMedium.copy(fontFamily = serif, fontWeight = FontWeight.Bold),
        displaySmall = displaySmall.copy(fontFamily = serif, fontWeight = FontWeight.Bold),
        headlineLarge = headlineLarge.copy(fontFamily = serif, fontWeight = FontWeight.Bold),
        headlineMedium = headlineMedium.copy(fontFamily = serif, fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontFamily = serif, fontWeight = FontWeight.Bold),
    )
}

/** The window background of each theme: light from above, stained glass, gold leaf, a sunset over Calvary. */
@Composable
fun ChristianBackdrop(modifier: Modifier = Modifier) {
    val theme = Christian.theme
    val p = theme.palette()
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        when (theme) {
            ChristianTheme.HEAVEN -> {
                drawRect(Brush.radialGradient(listOf(p.glow.copy(alpha = 0.45f), Color.Transparent), Offset(w * 0.6f, -h * 0.1f), w * 0.6f))
                for (i in 0 until 7) {
                    val x = w * (0.32f + i * 0.09f)
                    val ray = Path().apply { moveTo(w * 0.6f, -20f); lineTo(x - 60f, h); lineTo(x + 20f, h); close() }
                    drawPath(ray, Brush.verticalGradient(listOf(p.glow.copy(alpha = 0.10f), Color.Transparent), 0f, h * 0.9f))
                }
            }
            ChristianTheme.CATHEDRAL -> {
                drawRect(Brush.radialGradient(listOf(p.glow.copy(alpha = 0.12f), Color.Transparent), Offset(w * 0.85f, h * 0.2f), w * 0.45f))
                drawRect(Brush.radialGradient(listOf(Color(0xFF3A50D0).copy(alpha = 0.13f), Color.Transparent), Offset(w * 0.15f, h * 0.85f), w * 0.4f))
                drawRect(Brush.radialGradient(listOf(Color(0xFFB0306A).copy(alpha = 0.10f), Color.Transparent), Offset(w * 0.55f, h * 1.05f), w * 0.35f))
                drawRect(Brush.radialGradient(listOf(Color(0xFF7A3AD0).copy(alpha = 0.10f), Color.Transparent), Offset(w * 0.4f, -h * 0.05f), w * 0.35f))
            }
            ChristianTheme.ICON -> {
                val step = 28f
                var x = -h
                while (x < w) {
                    drawLine(p.acc.copy(alpha = 0.035f), Offset(x, h), Offset(x + h, 0f), 2f)
                    x += step
                }
                drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f)), Offset(w / 2, h / 2), maxOf(w, h) * 0.75f))
            }
            ChristianTheme.CALVARY -> {
                drawRect(Brush.radialGradient(listOf(p.glow.copy(alpha = 0.28f), Color.Transparent), Offset(w * 0.5f, h * 1.2f), w * 0.7f))
                val hill = Path().apply { moveTo(w * 0.55f, h); quadraticTo(w * 0.8f, h * 0.82f, w * 1.05f, h); close() }
                drawPath(hill, Color.Black.copy(alpha = 0.25f))
                val cx = w * 0.8f
                val top = h * 0.66f
                drawRect(Color.Black.copy(alpha = 0.25f), Offset(cx - 5f, top), Size(10f, h * 0.2f))
                drawRect(Color.Black.copy(alpha = 0.25f), Offset(cx - 32f, top + 26f), Size(64f, 9f))
            }
            ChristianTheme.MINIMAL -> drawRect(Brush.radialGradient(listOf(p.glow.copy(alpha = 0.05f), Color.Transparent), Offset(w * 0.5f, h * 0.35f), w * 0.4f))
        }
    }
}

private class Verse(val en: String, val uk: String, val refEn: String, val refUk: String)

private val Verses = listOf(
    Verse("I am the light of the world: he that followeth me shall not walk in darkness, but shall have the light of life.",
        "Я Світло для світу. Хто йде вслід за Мною, не буде ходити у темряві, але матиме світло життя.", "John 8:12", "Івана 8:12"),
    Verse("The Lord is my shepherd; I shall not want.", "Господь то мій Пастир, тож нужди не знатиму я!", "Psalm 23:1", "Псалом 23:1"),
    Verse("O sing unto the Lord a new song: sing unto the Lord, all the earth.", "Співайте для Господа пісню нову, співай Господеві, уся земле!", "Psalm 96:1", "Псалом 96:1"),
    Verse("Come unto me, all ye that labour and are heavy laden, and I will give you rest.", "Прийдіть до Мене, усі струджені та обтяжені, і Я вас заспокою!", "Matthew 11:28", "Матвія 11:28"),
    Verse("I can do all things through Christ which strengtheneth me.", "Я все можу в Тім, Хто мене підкріпляє, в Ісусі Христі.", "Philippians 4:13", "Филип'ян 4:13"),
    Verse("Let every thing that hath breath praise the Lord.", "Нехай кожне дихання хвалить Господа! Алілуя!", "Psalm 150:6", "Псалом 150:6"),
    Verse("For God so loved the world, that he gave his only begotten Son, that whosoever believeth in him should not perish, but have everlasting life.",
        "Бо так полюбив Бог світ, що дав Сина Свого Однородженого, щоб кожен, хто вірує в Нього, не згинув, але мав життя вічне.", "John 3:16", "Івана 3:16"),
    Verse("Ask, and it shall be given you; seek, and ye shall find; knock, and it shall be opened unto you.",
        "Просіть і буде вам дано, шукайте і знайдете, стукайте і відчинять вам.", "Matthew 7:7", "Матвія 7:7"),
    Verse("And now abideth faith, hope, charity, these three; but the greatest of these is charity.",
        "А тепер залишаються віра, надія, любов, оці три. Найбільша ж із них любов!", "1 Corinthians 13:13", "1 Коринтян 13:13"),
    Verse("This is the day which the Lord hath made; we will rejoice and be glad in it.", "Це день, що його Господь учинив, радіймо та тішмося в нім!", "Psalm 118:24", "Псалом 118:24"),
    Verse("Singing and making melody in your heart to the Lord.", "Співайте й грайте в серці своїм Господеві.", "Ephesians 5:19", "Ефесян 5:19"),
    Verse("Fear thou not; for I am with thee.", "Не бійся, бо Я із тобою!", "Isaiah 41:10", "Ісаї 41:10"),
)

// a new verse every time the app opens
private val launchVerse = kotlin.random.Random.nextInt(Verses.size)

/** Verse at the top of Home. */
@Composable
fun VerseCard(modifier: Modifier = Modifier) {
    val p = Christian.theme.palette()
    val v = Verses[launchVerse]
    val uk = I18n.lang == "uk"
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(p.verse))
            .border(1.dp, p.fg.copy(alpha = 0.09f), shape)
            .padding(horizontal = 22.dp, vertical = 18.dp),
    ) {
        Canvas(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).fillMaxWidth(0.12f).fillMaxSize()) {
            val s = minOf(size.width, size.height)
            val k = s / 100f
            val c = Offset(size.width / 2, size.height / 2)
            drawRect(p.acc.copy(alpha = 0.2f), Offset(c.x - 6 * k, c.y - 40 * k), Size(12 * k, 80 * k))
            drawRect(p.acc.copy(alpha = 0.2f), Offset(c.x - 26 * k, c.y - 22 * k), Size(52 * k, 11 * k))
        }
        Column(Modifier.fillMaxWidth(0.86f)) {
            Text(t("VERSE OF THE DAY"), color = p.acc, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Text("«${if (uk) v.uk else v.en}»", color = p.fg, fontFamily = FontFamily.Serif, fontSize = 19.sp, lineHeight = 27.sp, modifier = Modifier.padding(top = 8.dp))
            Text(if (uk) v.refUk else v.refEn, color = p.mut, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** "Day N without sin" next to the greeting, counted from the day the edition was unlocked. */
@Composable
fun SinlessBadge(since: Long) {
    val p = Christian.theme.palette()
    val days = ((app.nocturne.nowMillis() - since).coerceAtLeast(0) / 86_400_000L) + 1
    Text(
        t("Day %s without sin 😇", days),
        color = p.acc, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(p.acc.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

/** The edition's app icon: a gold cross with a halo (200-unit geometry). */
fun DrawScope.drawCrossIcon(background: IconBackground) {
    val k = size.minDimension / 200f
    val p = Christian.theme.palette()
    scale(k, k, pivot = Offset.Zero) {
        val center = Offset(100f, 100f)
        val bg = Brush.radialGradient(listOf(Color(0xFF1C2350), Color(0xFF080B1E)), Offset(100f, 70f), 150f)
        when (background) {
            IconBackground.SQUARE -> drawRoundRect(bg, size = Size(200f, 200f), cornerRadius = CornerRadius(44f))
            IconBackground.CIRCLE, IconBackground.ACRYLIC -> drawCircle(bg, 100f, center)
            IconBackground.NONE -> Unit
        }
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE2A0).copy(alpha = 0.45f), Color.Transparent), Offset(100f, 68f), 70f), 70f, Offset(100f, 68f))
        drawCircle(Color(0xFFFFE7A8).copy(alpha = 0.85f), 30f, Offset(100f, 62f), style = Stroke(5f))
        val gold = Brush.linearGradient(listOf(Color(0xFFFFF1C2), p.acc, Color(0xFFA8771E)), Offset(70f, 30f), Offset(130f, 175f))
        drawRoundRect(gold, Offset(89f, 34f), Size(22f, 138f), CornerRadius(5f))
        drawRoundRect(gold, Offset(58f, 70f), Size(84f, 21f), CornerRadius(5f))
    }
}

private val ServiceSongs = listOf(
    "Amazing Grace My Chains Are Gone Chris Tomlin", "How Great Thou Art Carrie Underwood", "Oceans Where Feet May Fail Hillsong UNITED",
    "Way Maker Leeland", "10,000 Reasons Bless the Lord Matt Redman", "Goodness of God Bethel Music", "What a Beautiful Name Hillsong Worship",
    "Holy Forever Chris Tomlin", "Graves Into Gardens Elevation Worship", "Raise a Hallelujah Bethel Music", "Build My Life Housefires",
    "Gratitude Brandon Lake", "Agnus Dei Michael W. Smith", "In Christ Alone Keith Getty", "Oh Happy Day Edwin Hawkins Singers",
    "Hallelujah Pentatonix", "Ave Maria Andrea Bocelli", "Hallelujah Chorus Handel Messiah", "Lord I Need You Matt Maher",
    "Молитва за Україну Боже великий єдиний хор", "Отче наш хор",
)

/** Fills the "Church service" playlist once, from searches on the user's own connection. */
suspend fun seedServicePlaylist(graph: app.nocturne.AppGraph) {
    val s = graph.settings.value
    if (!s.christianUnlocked || s.christianPlaylist) return
    val found = mutableListOf<app.nocturne.model.Track>()
    for (q in ServiceSongs) {
        val hit = runCatching { graph.youtube.search(q, app.nocturne.model.SearchFilter.SONGS) }.getOrDefault(emptyList())
            .filterIsInstance<app.nocturne.model.MediaEntry.Song>().firstOrNull()?.track
        if (hit != null && found.none { it.key == hit.key }) found += hit
    }
    if (found.size < 8) return
    graph.library.createPlaylist(t("Church service"), found)
    graph.settings.update { it.copy(christianPlaylist = true) }
}
