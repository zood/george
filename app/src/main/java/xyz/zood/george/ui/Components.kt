package xyz.zood.george.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import xyz.zood.george.R

// HeaderAction is an icon button at the end of a ScreenHeader.
class HeaderAction(@DrawableRes val icon: Int, val label: String, val onClick: () -> Unit)

/**
 * ScreenHeader is the top of the app's secondary screens: the status bar scrim, a back button,
 * the screen's title in capitals, and an optional action button. It ends at the bottom of the
 * back button's touch target, 12dp below the icon.
 */
@Composable
fun ScreenHeader(title: String, onBack: () -> Unit, action: HeaderAction? = null) {
    Column {
        StatusBarScrim()
        // IconButton has a 48dp touch target. These paddings put its 24dp icon 24dp from the
        // edge and 16dp below the status bar.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 4.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_left_24dp),
                    contentDescription = stringResource(R.string.back),
                    tint = colorResource(R.color.text_body),
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = allCaps(title),
                style = MaterialTheme.typography.titleSmall,
                color = colorResource(R.color.text_primary),
                modifier = Modifier.weight(1f),
            )
            if (action != null) {
                IconButton(onClick = action.onClick) {
                    Icon(
                        painter = painterResource(action.icon),
                        contentDescription = action.label,
                        tint = colorResource(R.color.text_body),
                    )
                }
            }
        }
    }
}

// StatusBarScrim fills the space behind the status bar with a translucent color, so the status
// bar icons are readable over the screen's content.
@Composable
fun StatusBarScrim() {
    Box(
        Modifier
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars)
            .background(colorResource(R.color.status_bar_scrim))
    )
}

// ZoodButton is a filled button with square corners and capitalized text, and an optional icon
// before the text.
@Composable
fun ZoodButton(text: String, onClick: () -> Unit, enabled: Boolean = true, @DrawableRes icon: Int = 0) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier.widthIn(min = 112.dp),
    ) {
        if (icon != 0) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        }
        Text(allCaps(text))
    }
}

// allCaps returns text in capital letters, by the rules of the configuration's language. Reading
// the language from the configuration makes the text change when the language does.
@Composable
fun allCaps(text: String): String {
    return text.uppercase(LocalConfiguration.current.locales[0])
}
