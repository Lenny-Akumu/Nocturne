package app.nocturne.ui.christian

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// 24-unit glyphs drawn for Christian Edition; even-odd fill cuts the inner shapes out.
private val Paths = mapOf(
    "Latin" to "M 10.75 2 L 13.25 2 L 13.25 7.5 L 18.5 7.5 L 18.5 10 L 13.25 10 L 13.25 22 L 10.75 22 L 10.75 10 L 5.5 10 L 5.5 7.5 L 10.75 7.5 Z",
    "LatinOutline" to "M 10.75 2 L 13.25 2 L 13.25 7.5 L 18.5 7.5 L 18.5 10 L 13.25 10 L 13.25 22 L 10.75 22 L 10.75 10 L 5.5 10 L 5.5 7.5 L 10.75 7.5 Z M 11.75 3 L 11.75 8.5 L 6.5 8.5 L 6.5 9 L 11.75 9 L 11.75 21 L 12.25 21 L 12.25 9 L 17.5 9 L 17.5 8.5 L 12.25 8.5 L 12.25 3 Z",
    "Church" to "M 11.25 1 L 12.75 1 L 12.75 2.75 L 14.5 2.75 L 14.5 4.25 L 12.75 4.25 L 12.75 6.6 L 19 11 L 19 22 L 14.5 22 L 14.5 17.5 A 2.5 2.5 0 0 0 9.5 17.5 L 9.5 22 L 5 22 L 5 11 L 11.25 6.6 L 11.25 4.25 L 9.5 4.25 L 9.5 2.75 L 11.25 2.75 Z",
    "Bible" to "M 5 3 L 17.5 3 A 1.5 1.5 0 0 1 19 4.5 L 19 19.5 A 1.5 1.5 0 0 1 17.5 21 L 5 21 Z M 11.25 6.5 L 11.25 9 L 8.75 9 L 8.75 10.75 L 11.25 10.75 L 11.25 17 L 13 17 L 13 10.75 L 15.5 10.75 L 15.5 9 L 13 9 L 13 6.5 Z",
    "Tablets" to "M 2.5 9.25 A 4.25 4.25 0 0 1 11 9.25 L 11 21 L 2.5 21 Z M 13 9.25 A 4.25 4.25 0 0 1 21.5 9.25 L 21.5 21 L 13 21 Z M 4.5 11.5 L 9 11.5 L 9 12.5 L 4.5 12.5 Z M 4.5 14.5 L 9 14.5 L 9 15.5 L 4.5 15.5 Z M 4.5 17.5 L 9 17.5 L 9 18.5 L 4.5 18.5 Z M 15 11.5 L 19.5 11.5 L 19.5 12.5 L 15 12.5 Z M 15 14.5 L 19.5 14.5 L 19.5 15.5 L 15 15.5 Z M 15 17.5 L 19.5 17.5 L 19.5 18.5 L 15 18.5 Z",
    "Seek" to "M 10 2 A 8 8 0 1 0 14.9 16.3 L 20.3 21.7 L 21.7 20.3 L 16.3 14.9 A 8 8 0 0 0 10 2 Z M 10 4 A 6 6 0 1 1 10 16 A 6 6 0 0 1 10 4 Z M 9.25 6.25 L 10.75 6.25 L 10.75 8.75 L 13.25 8.75 L 13.25 10.25 L 10.75 10.25 L 10.75 14 L 9.25 14 L 9.25 10.25 L 6.75 10.25 L 6.75 8.75 L 9.25 8.75 Z",
    "Candle" to "M 12 1.5 C 14.2 4 14.6 5.6 13.6 7.1 A 1.9 1.9 0 0 1 10.4 7.1 C 9.4 5.6 9.8 4 12 1.5 Z M 9.5 9 L 14.5 9 L 14.5 20 L 9.5 20 Z M 6.5 20 L 17.5 20 L 17.5 22 L 6.5 22 Z",
    "Sun" to "M 12 7.5 A 4.5 4.5 0 1 0 12 16.5 A 4.5 4.5 0 1 0 12 7.5 Z M 11.25 1 L 12.75 1 L 12.75 5 L 11.25 5 Z M 11.25 19 L 12.75 19 L 12.75 23 L 11.25 23 Z M 1 11.25 L 5 11.25 L 5 12.75 L 1 12.75 Z M 19 11.25 L 23 11.25 L 23 12.75 L 19 12.75 Z M 4.4 3.3 L 7.2 6.1 L 6.1 7.2 L 3.3 4.4 Z M 17.9 16.8 L 20.7 19.6 L 19.6 20.7 L 16.8 17.9 Z M 19.6 3.3 L 20.7 4.4 L 17.9 7.2 L 16.8 6.1 Z M 6.1 16.8 L 7.2 17.9 L 4.4 20.7 L 3.3 19.6 Z",
    "Angel" to "M 12 1.5 C 15 1.5 17.5 2.5 17.5 3.75 C 17.5 5 15 6 12 6 C 9 6 6.5 5 6.5 3.75 C 6.5 2.5 9 1.5 12 1.5 Z M 12 2.7 C 9.6 2.7 8 3.3 8 3.75 C 8 4.2 9.6 4.8 12 4.8 C 14.4 4.8 16 4.2 16 3.75 C 16 3.3 14.4 2.7 12 2.7 Z M 12 7.5 A 3.75 3.75 0 1 0 12 15 A 3.75 3.75 0 1 0 12 7.5 Z M 4 22 C 4 18 7.6 16.25 12 16.25 C 16.4 16.25 20 18 20 22 Z",
    "Fish" to "M 2 12 C 5 7.5 10.5 5.5 15 8.5 L 21 4.5 L 21 19.5 L 15 15.5 C 10.5 18.5 5 16.5 2 12 Z M 6.5 11 A 1 1 0 1 0 6.5 13 A 1 1 0 1 0 6.5 11 Z",
    "Jerusalem" to "M 10.9 2.5 L 13.1 2.5 L 13.1 10.9 L 21.5 10.9 L 21.5 13.1 L 13.1 13.1 L 13.1 21.5 L 10.9 21.5 L 10.9 13.1 L 2.5 13.1 L 2.5 10.9 L 10.9 10.9 Z M 5.4 3.6 L 6.6 3.6 L 6.6 5.4 L 8.4 5.4 L 8.4 6.6 L 6.6 6.6 L 6.6 8.4 L 5.4 8.4 L 5.4 6.6 L 3.6 6.6 L 3.6 5.4 L 5.4 5.4 Z M 5.4 15.6 L 6.6 15.6 L 6.6 17.4 L 8.4 17.4 L 8.4 18.6 L 6.6 18.6 L 6.6 20.4 L 5.4 20.4 L 5.4 18.6 L 3.6 18.6 L 3.6 17.4 L 5.4 17.4 Z M 17.4 3.6 L 18.6 3.6 L 18.6 5.4 L 20.4 5.4 L 20.4 6.6 L 18.6 6.6 L 18.6 8.4 L 17.4 8.4 L 17.4 6.6 L 15.6 6.6 L 15.6 5.4 L 17.4 5.4 Z M 17.4 15.6 L 18.6 15.6 L 18.6 17.4 L 20.4 17.4 L 20.4 18.6 L 18.6 18.6 L 18.6 20.4 L 17.4 20.4 L 17.4 18.6 L 15.6 18.6 L 15.6 17.4 L 17.4 17.4 Z",
)

// Material icon name -> glyph
private val Swap = mapOf(
    "Home" to "Church", "Search" to "Seek", "LibraryMusic" to "Bible", "Podcasts" to "Candle", "Radio" to "Sun",
    "Settings" to "Tablets", "Favorite" to "Latin", "FavoriteBorder" to "LatinOutline", "MusicNote" to "Latin",
    "Repeat" to "Jerusalem", "RepeatOne" to "Jerusalem", "Person" to "Angel", "AccountCircle" to "Angel",
    "Lyrics" to "Bible", "QueueMusic" to "Fish", "Bedtime" to "Candle", "Album" to "Latin", "Church" to "Church",
)

private val cache = HashMap<String, ImageVector?>()

/** Christian Edition glyph for a Material icon, or null to keep it. */
fun christianFor(v: ImageVector): ImageVector? = cache.getOrPut(v.name) {
    val simple = v.name.removePrefix("AutoMirrored.").substringAfter('.')
    val key = Swap[simple] ?: return@getOrPut null
    ImageVector.Builder("Christian.$key", 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes(Paths.getValue(key)), fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd)
        .build()
}
