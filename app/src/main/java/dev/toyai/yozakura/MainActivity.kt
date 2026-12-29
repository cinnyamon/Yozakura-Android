package dev.toyai.yozakura

import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import com.composables.icons.lucide.Gauge
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessagesSquare
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.Users
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.toyai.yozakura.ui.CallScreen
import dev.toyai.yozakura.ui.CharacterProfileScreen
import dev.toyai.yozakura.ui.ChatListScreen
import dev.toyai.yozakura.ui.ChatScreen
import dev.toyai.yozakura.ui.ChatViewModel
import dev.toyai.yozakura.ui.CharactersScreen
import dev.toyai.yozakura.ui.DashboardScreen
import dev.toyai.yozakura.ui.DrawScreen
import dev.toyai.yozakura.ui.FriendChatScreen
import dev.toyai.yozakura.ui.FriendsScreen
import dev.toyai.yozakura.ui.ImeState
import dev.toyai.yozakura.ui.FriendsViewModel
import dev.toyai.yozakura.ui.LogScreen
import dev.toyai.yozakura.ui.OnboardingScreen
import dev.toyai.yozakura.ui.PatternsScreen
import dev.toyai.yozakura.ui.PlaybackScreen
import dev.toyai.yozakura.ui.SettingsScreen
import dev.toyai.yozakura.ui.TopToastHost
import dev.toyai.yozakura.ui.Yozakura
import dev.toyai.yozakura.ui.YozakuraTheme
import dev.toyai.yozakura.ui.muted

class MainActivity : ComponentActivity() {
    /** Kept so the lifecycle hooks can hand the view model to the overlay. */
    private var vm: ChatViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // Sakura bloom over the launch, then the normal theme takes over.
        installSakuraSplash(savedInstanceState)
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
    // The four tab pages stay composed at all times, side by side in a row,
    // and switching tabs only slides that row. A tap therefore never pays the
    // cost of building a page from scratch, which is what made the old
    // cross-fade feel slow: the incoming page appeared late, near the end of
    // the animation. Detail routes (a chat, patterns, calls, the walkthrough)
    // ride in a small NavHost on top of the pager and cover it fully.
    var tab by rememberSaveable { mutableStateOf("chats") }
    val tabIndex = tabs.indexOfFirst { it.route == tab }.coerceAtLeast(0)
    val pagerX by animateFloatAsState(
        targetValue = tabIndex.toFloat(),
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "pagerX",
    )

    val backStack by nav.currentBackStackEntryAsState()
    // The bar only exists while no overlay is showing; "root" is the empty
    // base of the detail NavHost, i.e. the pager is the visible thing.
    val onOverlay = backStack?.destination?.route != "root"
    // Listen for the keyboard without reading its state here: only the bottom
    // bar and the visible chat react to it, so the pager doesn't recompose.
    ImeWatcher()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Screens draw edge to edge and handle their own system-bar insets,
        // so header and composer bands paint behind the status and gesture bars.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            // The keyboard covers the bar anyway, so reserving its height
            // while the IME is up would push page content into a gap above it.
            if (!onOverlay && !ImeState.open.value) {
                // Extend the bar's surface all the way under the system
                // gesture pill instead of leaving a bare gap at the bottom.
                NavigationBar(
                    containerColor = Color.Transparent,
                    windowInsets = WindowInsets(0),
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surface)
                        .windowInsetsPadding(WindowInsets.navigationBars),
                ) {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = t.route == tab,
                            onClick = { tab = t.route },
                            icon = { Icon(t.icon, contentDescription = t.label) },
                            label = { Text(t.label) },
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
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .graphicsLayer { clip = true },
        ) {
            // Stacked, not a Row: a Row would measure every page but the
            // first with the leftover width, collapsing them to zero.
            tabs.forEachIndexed { i, t ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { translationX = (i - pagerX) * size.width },
                ) {
                    when (t.route) {
                        "chats" -> ChatListScreen(nav, vm)
                        "dashboard" -> DashboardScreen(nav, vm)
                        "friends" -> FriendsScreen(nav, fvm)
                        else -> SettingsScreen(nav, vm)
                    }
                }
            }
            NavHost(
                navController = nav,
                startDestination = if (vm.settings.onboarded) "root" else "onboarding",
                // Each detail screen brings its own opaque backdrop, so on pop
                // the leaving screen slides away still fully painted instead of
                // losing its background over the pager.
                modifier = Modifier.fillMaxSize(),
                // Detail pages push in from the right over the pager and
                // leave the same way; the pager underneath never moves.
                enterTransition = {
                    slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it }
                },
                exitTransition = { fadeOut(tween(160, easing = FastOutSlowInEasing)) },
                popEnterTransition = { fadeIn(tween(120, easing = FastOutSlowInEasing)) },
                popExitTransition = {
                    slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { it }
                },
            ) {
                composable("root") {}
                composable("onboarding") { OverlayBackdrop { OnboardingScreen(nav, vm) } }
                composable("chat/{chatId}") { entry ->
                    OverlayBackdrop {
                        ChatScreen(nav, vm, entry.arguments?.getString("chatId") ?: "")
                    }
                }
                composable("friend/{friendId}") { entry ->
                    OverlayBackdrop {
                        FriendChatScreen(nav, fvm, entry.arguments?.getString("friendId") ?: "")
                    }
                }
                composable("call/{friendId}") { entry ->
                    OverlayBackdrop {
                        CallScreen(nav, fvm, entry.arguments?.getString("friendId") ?: "")
                    }
                }
                composable("characters") { OverlayBackdrop { CharactersScreen(nav, vm) } }
                composable("characters/{editId}") { entry ->
                    OverlayBackdrop {
                        CharactersScreen(nav, vm, entry.arguments?.getString("editId"))
                    }
                }
                composable("character/{charId}") { entry ->
                    OverlayBackdrop {
                        CharacterProfileScreen(nav, vm, entry.arguments?.getString("charId") ?: "")
                    }
                }
                composable("log") { OverlayBackdrop { LogScreen(nav, vm) } }
                composable("patterns") { OverlayBackdrop { PatternsScreen(nav, vm) } }
                composable("draw") { OverlayBackdrop { DrawScreen(nav, vm) } }
                composable("playback/{patternId}") { entry ->
                    OverlayBackdrop {
                        PlaybackScreen(nav, vm, entry.arguments?.getString("patternId") ?: "")
                    }
                }
            }
            // Transient notices ride above every page, overlays included, so a
            // failure is never only a red line nobody happens to be looking at.
            TopToastHost()
        }
    }
}

/** Opaque full-screen backdrop for every overlay destination. */
@Composable
private fun OverlayBackdrop(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        content()
    }
}

/**
 * Watches the soft keyboard without subscribing this composable to its state.
 * The listener sits on the window's content frame, which every inset dispatch
 * passes through before reaching Compose, and hands the insets straight back.
 */
@Composable
private fun ImeWatcher() {
    val root = LocalView.current.rootView
    val content = remember(root) { root.findViewById<View>(android.R.id.content) }
    DisposableEffect(content) {
        val listener = ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
            val open = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom > 0
            if (dev.toyai.yozakura.ui.ImeState.open.value != open) {
                dev.toyai.yozakura.ui.ImeState.open.value = open
            }
            insets
        }
        onDispose { ViewCompat.setOnApplyWindowInsetsListener(content, null) }
    }
}