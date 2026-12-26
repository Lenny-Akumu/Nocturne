package app.nocturne

import app.nocturne.i18n.t
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.Struct
import org.freedesktop.dbus.Tuple
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.annotations.Position
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant
import java.awt.image.BufferedImage

/** Tray icon: StatusNotifierItem on Linux (Waybar, KDE, GNOME with AppIndicator), the classic tray elsewhere. */
object AppTray {
    class Actions(val show: () -> Unit, val playPause: () -> Unit, val next: () -> Unit, val previous: () -> Unit, val quit: () -> Unit)

    @Volatile var available = false
        private set
    @Volatile private var awt: java.awt.TrayIcon? = null
    private var awtPlay: java.awt.MenuItem? = null
    private var sni: Sni? = null

    fun start(actions: Actions) {
        if (available) return
        // the old XEmbed tray is invisible on most Linux desktops: without a StatusNotifier host, closing just quits
        if (isLinux) sni = runCatching { Sni(actions).takeIf { it.register() } }.getOrNull()
        else runCatching { startAwt(actions) }
        available = sni != null || awt != null
    }

    fun update(playing: Boolean, title: String?) {
        sni?.update(playing, title)
        awt?.toolTip = title?.let { "Nocturne · $it" } ?: "Nocturne"
        awtPlay?.label = t(if (playing) "Pause" else "Play")
    }

    fun refreshIcon() {
        awt?.let { i -> AppIcon.forSize(java.awt.SystemTray.getSystemTray().trayIconSize.width)?.let { i.image = it } }
        sni?.iconChanged()
    }

    /** Pop-up message; false if there was nothing to show it with. */
    fun notify(title: String, text: String): Boolean {
        awt?.let { it.displayMessage(title, text, java.awt.TrayIcon.MessageType.INFO); return true }
        if (!isLinux) return false
        return runCatching { ProcessBuilder("notify-send", "-a", "Nocturne", "--", title, markup(text)).start(); true }.getOrDefault(false)
    }

    // the body is markup there, and it can be someone's message
    private fun markup(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** A bare icon for notifications only, when the app didn't ask for a tray. */
    fun ensureForNotify() {
        if (awt == null && sni == null && !isLinux) runCatching { startAwt(null) }
    }

    private fun startAwt(actions: Actions?) {
        if (!java.awt.SystemTray.isSupported()) return
        val tray = java.awt.SystemTray.getSystemTray()
        val image = AppIcon.forSize(tray.trayIconSize.width) ?: BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
        val icon = java.awt.TrayIcon(image, "Nocturne").apply { isImageAutoSize = true }
        if (actions != null) {
            icon.popupMenu = java.awt.PopupMenu().apply {
                fun item(label: String, run: () -> Unit) = add(java.awt.MenuItem(t(label)).apply { addActionListener { run() } })
                item("Show Nocturne", actions.show)
                addSeparator()
                awtPlay = item("Play", actions.playPause)
                item("Next", actions.next)
                item("Previous", actions.previous)
                addSeparator()
                item("Quit Nocturne", actions.quit)
            }
            icon.addMouseListener(object : java.awt.event.MouseAdapter() {
                override fun mouseClicked(e: java.awt.event.MouseEvent) {
                    if (e.button == java.awt.event.MouseEvent.BUTTON1) actions.show()
                    else if (e.button == java.awt.event.MouseEvent.BUTTON2) actions.playPause()
                }
            })
        }
        tray.add(icon)
        awt?.let { runCatching { tray.remove(it) } }
        awt = icon
    }
}


@DBusInterfaceName("org.kde.StatusNotifierItem")
interface StatusNotifierItem : DBusInterface {
    fun Activate(x: Int, y: Int)
    fun SecondaryActivate(x: Int, y: Int)
    fun ContextMenu(x: Int, y: Int)
    fun Scroll(delta: Int, orientation: String)

    class NewIcon(path: String) : DBusSignal(path)
    class NewToolTip(path: String) : DBusSignal(path)
    class NewStatus(path: String, val status: String) : DBusSignal(path, status)
}

@DBusInterfaceName("org.kde.StatusNotifierWatcher")
interface StatusNotifierWatcher : DBusInterface {
    fun RegisterStatusNotifierItem(service: String)
}

@DBusInterfaceName("com.canonical.dbusmenu")
interface DBusMenu : DBusInterface {
    fun GetLayout(parentId: Int, recursionDepth: Int, propertyNames: List<String>): LayoutReply<UInt32, MenuNode>
    fun GetGroupProperties(ids: List<Int>, propertyNames: List<String>): List<ItemProps>
    fun GetProperty(id: Int, name: String): Variant<*>
    fun Event(id: Int, eventId: String, data: Variant<*>, timestamp: UInt32)
    fun EventGroup(events: List<MenuEvent>): List<Int>
    fun AboutToShow(id: Int): Boolean
    fun AboutToShowGroup(ids: List<Int>): GroupReply<List<Int>, List<Int>>

    class LayoutUpdated(path: String, val revision: UInt32, val parent: Int) : DBusSignal(path, revision, parent)
}

class Pixmap(@field:Position(0) val w: Int, @field:Position(1) val h: Int, @field:Position(2) val data: ByteArray) : Struct()

class ToolTip(
    @field:Position(0) val icon: String,
    @field:Position(1) val pixmaps: List<Pixmap>,
    @field:Position(2) val title: String,
    @field:Position(3) val text: String,
) : Struct()

class MenuNode(
    @field:Position(0) val id: Int,
    @field:Position(1) val props: @JvmSuppressWildcards Map<String, Variant<*>>,
    @field:Position(2) val children: @JvmSuppressWildcards List<Variant<*>>,
) : Struct()

class ItemProps(@field:Position(0) val id: Int, @field:Position(1) val props: @JvmSuppressWildcards Map<String, Variant<*>>) : Struct()

class MenuEvent(
    @field:Position(0) val id: Int,
    @field:Position(1) val eventId: String,
    @field:Position(2) val data: Variant<*>,
    @field:Position(3) val timestamp: UInt32,
) : Struct()

// dbus-java reads the reply signature from the type arguments
class LayoutReply<A, B>(@field:Position(0) val revision: A, @field:Position(1) val layout: B) : Tuple()

class GroupReply<A, B>(@field:Position(0) val updates: A, @field:Position(1) val errors: B) : Tuple()

private class Sni(private val actions: AppTray.Actions) {
    private val conn: DBusConnection = DBusConnectionBuilder.forSessionBus().build()
    private val name = "org.kde.StatusNotifierItem-${ProcessHandle.current().pid()}-1"
    @Volatile private var playing = false
    @Volatile private var title: String? = null
    @Volatile private var revision = 1
    private val item = Item()
    private val menu = Menu()

    fun register(): Boolean = runCatching {
        conn.requestBusName(name)
        conn.exportObject(ITEM_PATH, item)
        conn.exportObject(MENU_PATH, menu)
        conn.getRemoteObject("org.kde.StatusNotifierWatcher", "/StatusNotifierWatcher", StatusNotifierWatcher::class.java)
            .RegisterStatusNotifierItem(name)
        true
    }.getOrElse { runCatching { conn.close() }; false }

    fun update(playing: Boolean, title: String?) {
        if (playing != this.playing) {
            this.playing = playing
            revision++
            runCatching { conn.sendMessage(DBusMenu.LayoutUpdated(MENU_PATH, UInt32(revision.toLong()), 0)) }
        }
        if (title != this.title) {
            this.title = title
            runCatching { conn.sendMessage(StatusNotifierItem.NewToolTip(ITEM_PATH)) }
        }
    }

    fun iconChanged() {
        runCatching { conn.sendMessage(StatusNotifierItem.NewIcon(ITEM_PATH)) }
    }

    private fun pixmaps(): List<Pixmap> = listOf(22, 32, 48, 64).mapNotNull { size ->
        val src = AppIcon.forSize(size) ?: return@mapNotNull null
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        img.createGraphics().apply {
            setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            drawImage(src, 0, 0, size, size, null)
            dispose()
        }
        val buf = java.nio.ByteBuffer.allocate(size * size * 4)
        for (y in 0 until size) for (x in 0 until size) buf.putInt(img.getRGB(x, y))
        Pixmap(size, size, buf.array())
    }.distinctBy { it.w }

    private inner class Item : StatusNotifierItem, Properties {
        override fun getObjectPath() = ITEM_PATH
        override fun isRemote() = false
        override fun Activate(x: Int, y: Int) = ui(actions.show)
        override fun SecondaryActivate(x: Int, y: Int) = ui(actions.playPause)
        override fun ContextMenu(x: Int, y: Int) = Unit
        override fun Scroll(delta: Int, orientation: String) = Unit

        override fun GetAll(iface: String): Map<String, Variant<*>> = mapOf(
            "Category" to Variant("ApplicationStatus"),
            "Id" to Variant("nocturne"),
            "Title" to Variant("Nocturne"),
            "Status" to Variant("Active"),
            "WindowId" to Variant(0),
            "IconName" to Variant(""),
            "IconPixmap" to Variant(pixmaps(), "a(iiay)"),
            "OverlayIconName" to Variant(""),
            "AttentionIconName" to Variant(""),
            "ToolTip" to Variant(ToolTip("", emptyList(), "Nocturne", title.orEmpty()), "(sa(iiay)ss)"),
            "ItemIsMenu" to Variant(false),
            "Menu" to Variant(DBusPath(MENU_PATH)),
        )

        @Suppress("UNCHECKED_CAST")
        override fun <A : Any?> Get(iface: String, prop: String): A = GetAll(iface)[prop]?.value as A
        override fun <A : Any?> Set(iface: String, prop: String, value: A) = Unit
    }

    private inner class Menu : DBusMenu, Properties {
        override fun getObjectPath() = MENU_PATH
        override fun isRemote() = false

        private fun entries(): List<Pair<Int, Map<String, Variant<*>>>> {
            fun label(s: String) = mapOf<String, Variant<*>>("label" to Variant(t(s)), "enabled" to Variant(true), "visible" to Variant(true))
            val sep = mapOf<String, Variant<*>>("type" to Variant("separator"), "visible" to Variant(true))
            return listOf(
                1 to label("Show Nocturne"),
                2 to sep,
                3 to label(if (playing) "Pause" else "Play"),
                4 to label("Next"),
                5 to label("Previous"),
                6 to sep,
                7 to label("Quit Nocturne"),
            )
        }

        private fun props(id: Int): Map<String, Variant<*>> =
            if (id == 0) mapOf("children-display" to Variant("submenu"))
            else entries().firstOrNull { it.first == id }?.second.orEmpty()

        override fun GetLayout(parentId: Int, recursionDepth: Int, propertyNames: List<String>): LayoutReply<UInt32, MenuNode> {
            val kids = if (parentId == 0 && recursionDepth != 0) entries().map { (id, p) -> Variant(MenuNode(id, p, emptyList()), "(ia{sv}av)") } else emptyList()
            return LayoutReply(UInt32(revision.toLong()), MenuNode(parentId, props(parentId), kids))
        }

        override fun GetGroupProperties(ids: List<Int>, propertyNames: List<String>): List<ItemProps> =
            (ids.ifEmpty { entries().map { it.first } }).map { ItemProps(it, props(it)) }

        override fun GetProperty(id: Int, name: String): Variant<*> = props(id)[name] ?: Variant("")

        override fun Event(id: Int, eventId: String, data: Variant<*>, timestamp: UInt32) {
            if (eventId != "clicked") return
            when (id) {
                1 -> ui(actions.show)
                3 -> ui(actions.playPause)
                4 -> ui(actions.next)
                5 -> ui(actions.previous)
                7 -> ui(actions.quit)
            }
        }

        override fun EventGroup(events: List<MenuEvent>): List<Int> {
            events.forEach { Event(it.id, it.eventId, it.data, it.timestamp) }
            return emptyList()
        }

        override fun AboutToShow(id: Int) = false
        override fun AboutToShowGroup(ids: List<Int>) = GroupReply<List<Int>, List<Int>>(emptyList(), emptyList())

        override fun GetAll(iface: String): Map<String, Variant<*>> = mapOf(
            "Version" to Variant(UInt32(3)),
            "TextDirection" to Variant("ltr"),
            "Status" to Variant("normal"),
            "IconThemePath" to Variant(emptyList<String>(), "as"),
        )

        @Suppress("UNCHECKED_CAST")
        override fun <A : Any?> Get(iface: String, prop: String): A = GetAll(iface)[prop]?.value as A
        override fun <A : Any?> Set(iface: String, prop: String, value: A) = Unit
    }

    private fun ui(run: () -> Unit) = javax.swing.SwingUtilities.invokeLater(run)

    companion object {
        const val ITEM_PATH = "/StatusNotifierItem"
        const val MENU_PATH = "/MenuBar"
    }
}
