package dev.toyai.yozakura

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import com.composables.icons.lucide.Gauge
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessagesSquare
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.Users
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.toyai.yozakura.ui.CallScreen
import dev.toyai.yozakura.ui.ChatListScreen
import dev.toyai.yozakura.ui.ChatScreen
import dev.toyai.yozakura.ui.ChatViewModel
import dev.toyai.yozakura.ui.DashboardScreen
import dev.toyai.yozakura.ui.FriendChatScreen
import dev.toyai.yozakura.ui.FriendsScreen
import dev.toyai.yozakura.ui.FriendsViewModel
import dev.toyai.yozakura.ui.LogScreen
import dev.toyai.yozakura.ui.OnboardingScreen
import dev.toyai.yozakura.ui.PatternsScreen
import dev.toyai.yozakura.ui.PlaybackScreen
import dev.toyai.yozakura.ui.SettingsScreen
import dev.toyai.yozakura.ui.Yozakura
import dev.toyai.yozakura.ui.YozakuraTheme
import dev.toyai.yozakura.ui.muted

class MainActivity : ComponentActivity() {
    /** Kept so the lifecycle hooks can hand the view model to the overlay. */
    private var vm: ChatViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is always dark, even when the system is in light mode, so
        // the system bar icons must always be light as well.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // Resume background playback if the user has it enabled, and keep the
        // friends relay socket alive whenever a relay session exists.
        val settings = dev.toyai.yozakura.data.AppSettings(this)
        if (settings.backgroundKeepAlive || settings.relayToken != null) {
            startForegroundService(
                android.content.Intent(this, dev.toyai.yozakura.data.KeepAliveService::class.java),
            )
        }
        setContent {
            val viewModel: ChatViewModel = viewModel()
            vm = viewModel
            val dynamic by viewModel.dynamicColors.collectAsState()
            YozakuraTheme(dynamicColors = dynamic) {
                YozakuraApp(viewModel)
            }
        }
    }

    // The floating control appears when the user leaves the app and disappears
    // when they come back, so it never covers the app they are using.
    override fun onStart() {
        super.onStart()
        dev.toyai.yozakura.ui.FloatingControl.hide()
    }

    override fun onStop() {
        super.onStop()
        val settings = dev.toyai.yozakura.data.AppSettings(this)
        if (settings.overlayEnabled) {
            dev.toyai.yozakura.ui.FloatingControl.show(this, vm ?: return)
        }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("chats", "Chats", Lucide.MessagesSquare),
    Tab("dashboard", "Room", Lucide.Gauge),
    Tab("friends", "Friends", Lucide.Users),
    Tab("settings", "Setup", Lucide.Settings),
)

@Composable
fun YozakuraApp(vm: ChatViewModel) {
    val nav = rememberNavController()
    val fvm: FriendsViewModel = viewModel()
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.init() }
    // Keep the relay informed when the selected toy changes, so friends see
    // the right device (and catalog) for this phone.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        vm.deviceId.collect { fvm.syncDevice(it) }
    }
    // First launch shows the walkthrough; everyone else lands on their chats.
    val start = if (vm.settings.onboarded) "chats" else "onboarding"

    val backStack by nav.currentBackStackEntryAsState()
    val showBar = tabs.any { it.route == backStack?.destination?.route }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Screens draw edge to edge and handle their own system-bar insets,
        // so header and composer bands paint behind the status and gesture bars.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBar) {
                // Extend the bar's surface all the way under the system
                // gesture pill instead of leaving a bare gap at the bottom.
                NavigationBar(
                    containerColor = Color.Transparent,
                    windowInsets = WindowInsets(0),
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surface)
                        .windowInsetsPadding(WindowInsets.navigationBars),
                ) {
                    tabs.forEach { tab ->
                        val selected = backStack?.destination?.hierarchy
                            ?.any { it.route == tab.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                unselectedIconColor = MaterialTheme.colorScheme.muted,
                                unselectedTextColor = MaterialTheme.colorScheme.muted,
                                indicatorColor = MaterialTheme.colorScheme.surfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = start,
            modifier = Modifier.padding(padding),
            // Quick, springy cross-fade with a hint of travel: the app should
            // feel instant, not like a page load.
            enterTransition = {
                fadeIn(tween(180)) +
                    slideInHorizontally(tween(260)) { it / 20 }
            },
            exitTransition = { fadeOut(tween(140)) },
            popEnterTransition = { fadeIn(tween(180)) },
            popExitTransition = {
                fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { it / 20 }
            },
        ) {
            composable("onboarding") { OnboardingScreen(nav, vm) }
            composable("chats") { ChatListScreen(nav, vm) }
            composable("chat/{chatId}") { entry ->
                ChatScreen(nav, vm, entry.arguments?.getString("chatId") ?: "")
            }
            composable("dashboard") { DashboardScreen(nav, vm) }
            composable("friends") { FriendsScreen(nav, fvm) }
            composable("friend/{friendId}") { entry ->
                FriendChatScreen(nav, fvm, entry.arguments?.getString("friendId") ?: "")
            }
            composable("call/{friendId}") { entry ->
                CallScreen(nav, fvm, entry.arguments?.getString("friendId") ?: "")
            }
            composable("log") { LogScreen(nav, vm) }
            composable("patterns") { PatternsScreen(nav, vm) }
            composable("playback/{patternId}") { entry ->
                PlaybackScreen(nav, vm, entry.arguments?.getString("patternId") ?: "")
            }
            composable("settings") { SettingsScreen(vm) }
        }
    }
}