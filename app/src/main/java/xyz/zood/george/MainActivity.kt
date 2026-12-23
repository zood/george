package xyz.zood.george

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.navigation.compose.rememberNavController
import xyz.zood.george.ui.ROUTE_MAIN
import xyz.zood.george.ui.ROUTE_ONBOARDING
import xyz.zood.george.ui.ZoodNavHost
import xyz.zood.george.ui.ZoodTheme

// MainActivity is the launcher activity. Home screen shortcuts refer to it by name, so it must
// not be renamed.
class MainActivity : AppCompatActivity() {

    // logoutListener shows the welcome screen when the app logs out. AuthenticationManager holds
    // weak references to its listeners, so this one is kept in a field.
    private val logoutListener = object : AuthenticationManager.Listener {
        override fun onUserLoggedOut() {
            showWelcome()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.enableEdgeToEdge(window)

        // Is there a user account here? If not, send them to the login/sign up screen
        if (!AuthenticationManager.isLoggedIn(this)) {
            showWelcome()
            return
        }
        AuthenticationManager.get().addListener(logoutListener)

        val prefs = Prefs.get(this)
        val accessToken = prefs.accessToken
        if (accessToken == null) {
            throw RuntimeException("Access token should not be null at this point")
        }
        val keyPair = prefs.keyPair
        if (keyPair == null) {
            throw RuntimeException("Key pair should not be null at this point")
        }

        // The NavHost only uses the start route the first time. After a recreation it restores
        // the back stack it saved.
        val startRoute: String
        if (prefs.shownOnboarding) {
            startRoute = ROUTE_MAIN
        } else {
            startRoute = ROUTE_ONBOARDING
        }

        setContent {
            ZoodTheme {
                // The system bar icons are dark on the light theme and light on the dark theme.
                // The window doesn't update them when the theme is changed in the app's settings.
                val view = LocalView.current
                SideEffect {
                    Utils.applySystemBarAppearance(window, view)
                }

                val nav = rememberNavController()
                ZoodNavHost(nav, startRoute, accessToken, keyPair)
            }
        }
    }

    override fun onDestroy() {
        AuthenticationManager.get().removeListener(logoutListener)
        super.onDestroy()
    }

    private fun showWelcome() {
        startActivity(WelcomeActivity.newIntent(this))
        finish()
    }

    companion object {
        fun newIntent(ctx: Context): Intent {
            return Intent(ctx, MainActivity::class.java)
        }
    }
}
