package app.nocturne.data

import app.nocturne.ui.theme.FontPack
import app.nocturne.ui.theme.bundledFont
import kotlin.test.Test
import kotlin.test.assertNotNull

class FontPackTest {
    @Test fun everyFontLoads() {
        FontPack.all.mapNotNull { it.file }.forEach { assertNotNull(bundledFont(it), it) }
        assertNotNull(FontPack.monocraft())
    }
}
