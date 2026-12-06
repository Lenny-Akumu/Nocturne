package app.nocturne

/**
 * Mouse side buttons → back / forward.
 * XToolkit shifts X11 buttons above the wheel by 2: horizontal tilt (X 6/7) comes in as AWT 4/5,
 * the real side buttons (X 8/9) as AWT 6/7. Windows, macOS and WLToolkit give side buttons as 4/5.
 */
object MouseNav {
    enum class Nav { BACK, FORWARD }

    val x11: Boolean by lazy { runCatching { java.awt.Toolkit.getDefaultToolkit().javaClass.name == "sun.awt.X11.XToolkit" }.getOrDefault(false) }

    fun of(awtButton: Int, x11: Boolean = this.x11): Nav? = if (x11) when (awtButton) {
        6 -> Nav.BACK
        7 -> Nav.FORWARD
        else -> null
    } else when (awtButton) {
        4 -> Nav.BACK
        5 -> Nav.FORWARD
        else -> null
    }
}
