package app.nocturne.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// YouTube play badge, same naming as Material ("Rounded.…") so the Fluent and pixel sets pick it up.
private const val Badge = "M 6 5 h 12 a 4 4 0 0 1 4 4 v 6 a 4 4 0 0 1 -4 4 H 6 a 4 4 0 0 1 -4 -4 V 9 a 4 4 0 0 1 4 -4 z M 10 9 v 6 l 5.2 -3 z"
private const val Ring = "M 6.25 5 h 11.5 A 4.25 4.25 0 0 1 22 9.25 v 5.5 A 4.25 4.25 0 0 1 17.75 19 H 6.25 A 4.25 4.25 0 0 1 2 14.75 v -5.5 A 4.25 4.25 0 0 1 6.25 5 z " +
    "M 6.25 6.5 A 2.75 2.75 0 0 0 3.5 9.25 v 5.5 a 2.75 2.75 0 0 0 2.75 2.75 h 11.5 a 2.75 2.75 0 0 0 2.75 -2.75 v -5.5 A 2.75 2.75 0 0 0 17.75 6.5 z " +
    "M 10.25 9.4 v 5.2 l 4.4 -2.6 z"
private const val Slash = "M 2.47 3.53 a 0.75 0.75 0 0 1 1.06 -1.06 l 18 18 a 0.75 0.75 0 0 1 -1.06 1.06 z"
// the badge with a gap cut around the slash, like Material's *Off icons
private const val Cut = "M 0 0 H 24 V 24 H 0 z M 20.47 22.6 L 22.6 20.47 L 3.53 1.4 L 1.4 3.53 z"

private fun icon(name: String, vararg layers: Pair<String, Boolean>): ImageVector {
    val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    layers.forEach { (d, evenOdd) ->
        b.addPath(addPathNodes(d), fill = SolidColor(Color.Black), pathFillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero)
    }
    return b.build()
}

private fun cutOff(name: String, shape: String): ImageVector {
    val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    b.addGroup(clipPathData = addPathNodes(Cut))
    b.addPath(addPathNodes(shape), fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd)
    b.clearGroup()
    b.addPath(addPathNodes(Slash), fill = SolidColor(Color.Black))
    return b.build()
}

val YouTubeIcon: ImageVector by lazy { icon("Rounded.YouTube", Badge to true) }
val YouTubeOffIcon: ImageVector by lazy { cutOff("Rounded.YouTubeOff", Ring) }

internal fun fluentYouTube(simple: String): ImageVector? = when (simple) {
    "YouTube" -> icon("Fluent.Rounded.YouTube", Ring to true)
    "YouTubeOff" -> cutOff("Fluent.Rounded.YouTubeOff", Ring)
    else -> null
}
