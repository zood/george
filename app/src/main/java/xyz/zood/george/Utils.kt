package xyz.zood.george

import android.content.Context
import android.content.res.Configuration
import android.view.View
import android.view.Window
import androidx.annotation.AnyThread
import androidx.annotation.StringRes
import androidx.annotation.UiThread
import androidx.core.view.WindowCompat
import java.util.Locale
import java.util.regex.Pattern

object Utils {

    private val usernamePattern: Pattern = Pattern.compile("^[a-z0-9]{5,}$")
    private val atSign: Pattern = Pattern.compile("@")
    private val dot: Pattern = Pattern.compile("\\.")

    fun map(vararg args: Any?): Map<String, Any?> {
        if (args.size % 2 != 0) {
            throw IllegalArgumentException("You need to provide an even number of arguments. (Keys and values)")
        }
        val map = HashMap<String, Any?>()
        var i = 0
        while (i < args.size) {
            map[args[i] as String] = args[i + 1]
            i += 2
        }
        return map
    }

    /**
     * Use dark status and navigation bar icons in the light theme, and light icons in the dark theme.
     */
    @UiThread
    fun applySystemBarAppearance(window: Window, view: View) {
        val lightBars = !isNightMode(view.context)
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = lightBars
        controller.isAppearanceLightNavigationBars = lightBars
    }

    @AnyThread
    fun isNightMode(ctx: Context): Boolean {
        val nightMode = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightMode == Configuration.UI_MODE_NIGHT_YES
    }

    fun dpsToPix(ctx: Context, dps: Int): Int {
        val scale = ctx.resources.displayMetrics.density
        return (dps * scale + 0.5f).toInt()
    }

    @AnyThread
    fun isValidUsername(username: String?): Boolean {
        if (username == null) {
            return false
        }

        return usernamePattern.matcher(username.lowercase(Locale.US)).matches()
    }

    @StringRes
    fun getInvalidUsernameReason(username: CharSequence?): Int {
        if (username == null) {
            return R.string.username_missing
        }
        val lc = username.toString().lowercase(Locale.US)
        // Check if it's valid, before making any other assumptions.
        if (usernamePattern.matcher(lc).matches()) {
            // valid username - 0 means no error
            return 0
        }
        if (lc.length < 5) {
            return R.string.too_short
        }
        return R.string.invalid_characters_msg
    }

    fun isValidEmail(email: String): Boolean {
        // Pattern.split, like Java's String.split, drops trailing empty strings. Kotlin's
        // String.split doesn't, which would change the results.
        val parts = atSign.split(email)
        if (parts.size != 2) {
            return false
        }
        val local = parts[0]
        if (local.isEmpty() || local.length > 64) {
            return false
        }

        // check if we have the format of a domain
        val domain = parts[1]
        if (domain.isEmpty() || domain.length > 255) {
            return false
        }
        val domainParts = dot.split(domain)
        if (domainParts.size < 2) {
            return false
        }
        if (domainParts[domainParts.size - 1].length < 2) {
            return false
        }
        return true
    }
}
