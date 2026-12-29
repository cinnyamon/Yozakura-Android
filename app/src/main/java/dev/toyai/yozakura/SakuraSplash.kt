package dev.toyai.yozakura

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.animation.PathInterpolator
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

private const val EXIT_MILLIS = 320L

/**
 * Shows the sakura splash, then switches the activity to your normal theme.
 * Required once the activity uses Theme.Sakura.Splash: without it an AppCompat activity
 * crashes on launch. Call it BEFORE super.onCreate():
 *
 *     override fun onCreate(savedInstanceState: Bundle?) {
 *         installSakuraSplash(savedInstanceState)
 *         // or, to wait for your data: installSakuraSplash(savedInstanceState) { viewModel.isLoaded }
 *         super.onCreate(savedInstanceState)
 *         ...
 *     }
 */
fun Activity.installSakuraSplash(savedInstanceState: Bundle?, isReady: () -> Boolean = { true }) {
    val splash = installSplashScreen()
    splash.setKeepOnScreenCondition { !isReady() }

    // On Android 11 and older an exit animation would replay the splash on every screen rotation.
    if (Build.VERSION.SDK_INT < 31 && savedInstanceState != null) return

    splash.setOnExitAnimationListener { screen ->
        // Let the flower finish opening. Both values are 0 on Android 11 and older.
        val bloomEnds = screen.iconAnimationStartMillis + screen.iconAnimationDurationMillis
        val wait = (bloomEnds - System.currentTimeMillis())
            .coerceIn(0L, screen.iconAnimationDurationMillis)

        // Scale and fade only: Android 12+ cannot rotate the view that holds an animated icon.
        screen.iconView.animate()
            .scaleX(1.18f).scaleY(1.18f).alpha(0f)
            .setInterpolator(PathInterpolator(0.3f, 0f, 0.8f, 0.15f))
            .setStartDelay(wait).setDuration(EXIT_MILLIS)
            .start()
        screen.view.animate()
            .alpha(0f)
            .setStartDelay(wait + EXIT_MILLIS / 2).setDuration(EXIT_MILLIS / 2 + 60)
            .withEndAction { screen.remove() }
            .start()
    }
}