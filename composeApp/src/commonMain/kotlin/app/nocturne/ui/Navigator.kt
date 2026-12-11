package app.nocturne.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.nocturne.model.CollectionRef

sealed interface Screen {
    data object Home : Screen
    data object Search : Screen
    data object Library : Screen
    data object Settings : Screen
    data object Profile : Screen
    data object Podcasts : Screen
    data object Radio : Screen
    data class Collection(val ref: CollectionRef) : Screen
    data class SettingsPage(val page: app.nocturne.ui.screens.SettingsCategory) : Screen
    data object Recaps : Screen
    data object History : Screen
    data class Recap(val id: String) : Screen
    data object VibePad : Screen
    data class Tracks(val title: String, val subtitle: String, val tracks: List<app.nocturne.model.Track>) : Screen
    data object Friends : Screen
    data object Chats : Screen
    data class Chat(val friendId: String) : Screen
    /** Mine when [friendId] is null, else the taste match with that friend. */
    data class MusicDna(val friendId: String?) : Screen
}

class Navigator {
    private val tabs = listOf(Screen.Home, Screen.Search, Screen.Library, Screen.Podcasts, Screen.Radio)
    val stack = mutableStateListOf<Screen>(Screen.Home)
    // screens left with back(), for mouse "forward" on desktop
    private val ahead = mutableListOf<Screen>()

    var playerExpanded by mutableStateOf(false)
    var homeRefresh by mutableStateOf(0)

    val current: Screen get() = stack.last()
    val currentTab: Screen get() = stack.lastOrNull { it in tabs || it == Screen.Settings } ?: Screen.Home
    val canGoBack: Boolean get() = playerExpanded || stack.size > 1

    /** Which way the last move went, for the page transition: 1 deeper, -1 back, 0 a tab switch. */
    var lastMove = 0
        private set

    fun push(screen: Screen) {
        lastMove = 1
        playerExpanded = false
        ahead.clear()
        if (stack.last() != screen) stack.add(screen)
    }

    fun selectTab(tab: Screen) {
        if (current == tab) {
            if (tab == Screen.Home) homeRefresh++
            return
        }
        lastMove = 0
        ahead.clear()
        stack.clear()
        if (tab != Screen.Home) stack.add(Screen.Home)
        stack.add(tab)
    }

    fun requestCollapse() {
        playerExpanded = false
    }

    fun back(): Boolean {
        if (playerExpanded) {
            playerExpanded = false
            return true
        }
        if (stack.size <= 1) return false
        lastMove = -1
        ahead.add(stack.removeAt(stack.lastIndex))
        return true
    }

    fun forward(): Boolean {
        val next = ahead.removeLastOrNull() ?: return false
        lastMove = 1
        playerExpanded = false
        stack.add(next)
        return true
    }
}
