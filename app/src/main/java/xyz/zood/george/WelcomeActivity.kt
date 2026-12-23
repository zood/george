package xyz.zood.george

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import xyz.zood.george.ui.WelcomeScreen
import xyz.zood.george.ui.ZoodTheme

// WelcomeActivity lets a user who isn't logged in on this phone sign in or register. It starts
// MainActivity once the user is logged in.
class WelcomeActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.enableEdgeToEdge(window)

        setContent {
            ZoodTheme {
                // The system bar icons are dark on the light theme and light on the dark theme.
                val view = LocalView.current
                SideEffect {
                    Utils.applySystemBarAppearance(window, view)
                }
                WelcomeScreen(onLoggedIn = { showMainActivity() })
            }
        }
    }

    private fun showMainActivity() {
        startActivity(MainActivity.newIntent(this))
        finish()
    }

    companion object {
        fun newIntent(ctx: Context): Intent {
            return Intent(ctx, WelcomeActivity::class.java)
        }
    }
}
