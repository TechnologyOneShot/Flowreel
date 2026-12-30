package com.flowreel.app

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.flowreel.app.navigation.FlowreelNavHost
import com.flowreel.core.designsystem.theme.FlowreelTheme
import com.flowreel.core.designsystem.theme.resolveDark
import com.flowreel.core.player.pip.PipSupport
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

private val LIGHT_NAV_SCRIM = android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DARK_NAV_SCRIM = android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b)

/**
 * Rule 1 — this is the ONLY Activity in the app (Section 2/33: single-Activity
 * Compose architecture). It hosts navigation and theming and nothing else;
 * no business logic, no direct repository access — [PipSupport] and the
 * theme-only [MainViewModel] are the exceptions, and both are thin reads of
 * shared state, not feature logic.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var pipSupport: PipSupport

    private val mainViewModel: MainViewModel by viewModels()

    // Set by the composition once the NavController exists; see onNewIntent.
    private var navController: NavHostController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val themeSettings by mainViewModel.themeSettings.collectAsState()
            val settings = themeSettings
            // Not read from DataStore yet (a few frames at most): draw nothing
            // rather than flash the wrong theme or block the main thread.
            if (settings != null) {
                val darkTheme = settings.themeMode.resolveDark(systemDark = isSystemInDarkTheme())

                // enableEdgeToEdge()'s default follows the *system* dark mode;
                // if the user forces Dark (or Light) in Settings, the status
                // and navigation bar icons must follow the *app's* choice or
                // they end up dark-on-dark / light-on-light.
                DisposableEffect(darkTheme) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.auto(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                        ) { darkTheme },
                        navigationBarStyle = SystemBarStyle.auto(LIGHT_NAV_SCRIM, DARK_NAV_SCRIM) { darkTheme },
                    )
                    onDispose {}
                }

                FlowreelApp(
                    settings,
                    onNavControllerReady = { navController = it },
                    onScreenView = mainViewModel::onScreenView,
                )
            }
        }
    }

    /**
     * Section 12 — "enter PiP automatically... depending on UX": this fires
     * when the user presses Home or opens the recent-apps switcher (but NOT
     * on back), which is exactly the "leaving the app while still watching"
     * moment PiP exists for. [PipSupport.eligibility] is only true while the
     * Watch screen is showing a video whose `pipAllowed` capability the
     * backend actually granted — see WatchViewModel.
     */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val eligibility = pipSupport.eligibility.value
        if (eligibility.isEligible) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(eligibility.aspectRatioWidth, eligibility.aspectRatioHeight))
                .build()
            runCatching { enterPictureInPictureMode(params) }
        }
    }

    /**
     * Section 37 — `launchMode="singleTop"` means a share link or a
     * notification tap that arrives while the app is already on top is
     * delivered here instead of to a new Activity. Navigation Compose routes
     * a deep link on a cold start by itself; for this warm case it has to be
     * handed the Intent. An Intent that matches no destination (a plain
     * launcher tap) is simply ignored.
     *
     * Not verified on a device: if the library also handles this itself on
     * your version, a link could navigate twice — check that first.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        navController?.handleDeepLink(intent)
    }

    /** Section 12 — "restore fullscreen correctly": the Watch screen observes this via PipSupport and swaps its own layout back automatically once it flips to false. */
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipSupport.setInPipMode(isInPictureInPictureMode)
    }
}

@Composable
private fun FlowreelApp(
    settings: ThemeSettings,
    onNavControllerReady: (NavHostController) -> Unit,
    onScreenView: (String?) -> Unit,
) {
    NotificationPermissionEffect()
    FlowreelTheme(themeMode = settings.themeMode, useDynamicColor = settings.dynamicColor) {
        Surface(modifier = Modifier.fillMaxSize()) {
            val navController = rememberNavController()
            LaunchedEffect(navController) { onNavControllerReady(navController) }
            DisposableEffect(navController) {
                val listener = NavController.OnDestinationChangedListener { _, destination, _ -> onScreenView(destination.route) }
                navController.addOnDestinationChangedListener(listener)
                onDispose { navController.removeOnDestinationChangedListener(listener) }
            }
            FlowreelNavHost(navController = navController)
        }
    }
}
