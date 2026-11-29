package app.nocturne

import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// Needs a session bus (TRAY_BUS=1 with DBUS_SESSION_BUS_ADDRESS set); a fake watcher stands in for Waybar.
class TrayBusTest {
    private class Watcher : StatusNotifierWatcher {
        @Volatile var registered: String? = null
        override fun getObjectPath() = "/StatusNotifierWatcher"
        override fun isRemote() = false
        override fun RegisterStatusNotifierItem(service: String) { registered = service }
    }

    @Test
    fun trayOnTheBus() {
        if (System.getenv("TRAY_BUS") == null) return
        val host = DBusConnectionBuilder.forSessionBus().build()
        val watcher = Watcher()
        host.requestBusName("org.kde.StatusNotifierWatcher")
        host.exportObject(watcher)
        val calls = mutableListOf<String>()
        AppTray.start(AppTray.Actions({ calls += "show" }, { calls += "play" }, { calls += "next" }, { calls += "prev" }, { calls += "quit" }))
        assertTrue(AppTray.available)
        val name = watcher.registered!!

        val props = host.getRemoteObject(name, "/StatusNotifierItem", Properties::class.java)
        val all = props.GetAll("org.kde.StatusNotifierItem")
        assertEquals("nocturne", all["Id"]!!.value)
        println("item: " + all.keys + " pixmaps sig=" + all["IconPixmap"]!!.sig)

        val menu = host.getRemoteObject(name, "/MenuBar", DBusMenu::class.java)
        val layout = menu.GetLayout(0, -1, emptyList())
        println("layout rev=${layout.revision} kids=${layout.layout.children.size}")
        assertEquals(7, layout.layout.children.size)
        AppTray.update(true, "Song — Artist")
        val again = menu.GetLayout(0, -1, emptyList())
        @Suppress("UNCHECKED_CAST")
        val first = again.layout.children[2].value
        println("play item: $first")
        menu.Event(4, "clicked", Variant(0), UInt32(0))
        menu.Event(7, "clicked", Variant(0), UInt32(0))
        menu.GetGroupProperties(listOf(1, 3), emptyList()).forEach { println("group ${it.id} ${it.props}") }
        val tip = props.Get<Any>("org.kde.StatusNotifierItem", "ToolTip")
        println("tooltip $tip")
        javax.swing.SwingUtilities.invokeAndWait {}
        Thread.sleep(300)
        javax.swing.SwingUtilities.invokeAndWait {}
        assertEquals(listOf("next", "quit"), calls)
        host.close()
    }
}
