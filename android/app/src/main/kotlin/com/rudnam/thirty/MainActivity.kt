package com.rudnam.thirty

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.rudnam.thirty.core.data.GoogleReturn
import com.rudnam.thirty.core.data.GoogleReturns
import com.rudnam.thirty.core.data.PlayStoreUpdates
import com.rudnam.thirty.core.datastore.Appearance
import com.rudnam.thirty.core.designsystem.theme.ThirtyTheme
import com.rudnam.thirty.core.ui.openWeb
import com.rudnam.thirty.ui.ThirtyApp
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The app's one activity. It draws edge to edge, keeps the splash screen
 * until the session is known, and passes Google sign-in coming back from the
 * browser (<package>://auth) to the sign-in page.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainActivityViewModel by viewModels()

    @Inject lateinit var googleReturns: GoogleReturns

    @Inject lateinit var playUpdates: PlayStoreUpdates

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(wrapLocaleContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        val start = SystemClock.uptimeMillis()
        // Until the session is known; never more than 3 s.
        splash.setKeepOnScreenCondition { viewModel.uiState.value == MainUiState.Loading && SystemClock.uptimeMillis() - start < 3_000 }
        enableEdgeToEdge()
        if (savedInstanceState == null) route(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val ready = state as? MainUiState.Ready ?: return@setContent
            val dark = when (ready.appearance) {
                Appearance.System -> isSystemInDarkTheme()
                Appearance.Light -> false
                Appearance.Dark -> true
            }
            // The status and navigation bars' icons follow the app's appearance, not only the phone's.
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            ThirtyTheme(darkTheme = dark) {
                ThirtyApp(signedIn = ready.signedIn, shell = viewModel, onPlayUpdate = ::updateFromPlay)
            }
        }
    }

    /** Play's update screen; if Play has nothing to install after all, the app's Play Store page. */
    private fun updateFromPlay() {
        lifecycleScope.launch {
            if (!playUpdates.start(this@MainActivity)) openWeb("https://play.google.com/store/apps/details?id=$packageName")
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.resumed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        route(intent)
    }

    private fun route(intent: Intent) {
        val data = intent.data ?: return
        if (data.scheme != packageName || data.host != "auth") return
        googleReturns.send(GoogleReturn(data.getQueryParameter("code"), data.getQueryParameter("signin_error")))
        // Handled: not again if the activity is remade.
        intent.data = null
    }
}
