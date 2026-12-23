package xyz.zood.george.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.zood.george.R

// ZoodTheme is the Material 3 theme for Compose screens. It uses the color resources of the
// activities' AppTheme and sets every Material 3 color role.
@Composable
fun ZoodTheme(content: @Composable () -> Unit) {
    val colors: ColorScheme
    // isSystemInDarkTheme also reports the theme chosen in the app's settings, because
    // App.applyNightMode sets the activity's configuration.
    if (isSystemInDarkTheme()) {
        colors = darkColors()
    } else {
        colors = lightColors()
    }
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}

@Composable
private fun lightColors(): ColorScheme {
    // Both color schemes set every role, so none of Material 3's default purple palette shows.
    // A role with a matching color in res/values*/colors.xml uses that color. The containers and
    // the secondary, tertiary, error and inverse colors come from the Zood blue seed #5cd1ff in
    // Material Theme Builder (the TonalSpot scheme at standard contrast), which can regenerate
    // them.
    //
    // Material 3 draws text buttons, radio buttons, switches and links in the primary color.
    // Zood blue on white has a contrast ratio of 1.8:1, below the 4.5:1 that text requires, so
    // the light theme's primary is the generated darker blue (6.5:1).
    val background = colorResource(R.color.background)
    return lightColorScheme(
        primary = Color(0xFF126682),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFBDE9FF),
        onPrimaryContainer = Color(0xFF004D64),
        inversePrimary = Color(0xFF8BD0EF),
        secondary = Color(0xFF4D616C),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD0E6F2),
        onSecondaryContainer = Color(0xFF354A53),
        tertiary = Color(0xFF5D5B7D),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFE3DFFF),
        onTertiaryContainer = Color(0xFF454364),
        background = background,
        onBackground = colorResource(R.color.text_body),
        surface = colorResource(R.color.surface),
        onSurface = colorResource(R.color.text_body),
        surfaceVariant = Color(0xFFDCE4E9),
        onSurfaceVariant = colorResource(R.color.text_secondary),
        surfaceTint = Color(0xFF126682),
        inverseSurface = Color(0xFF2C3134),
        inverseOnSurface = Color(0xFFEDF1F5),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF93000A),
        outline = colorResource(R.color.text_tertiary),
        outlineVariant = colorResource(R.color.outline),
        scrim = Color(0xFF000000),
        surfaceBright = background,
        surfaceDim = Color(0xFFD6DBDE),
        surfaceContainerLowest = background,
        surfaceContainerLow = Color(0xFFF0F4F8),
        surfaceContainer = Color(0xFFEAEEF2),
        surfaceContainerHigh = Color(0xFFE4E9EC),
        surfaceContainerHighest = Color(0xFFDFE3E7),
    )
}

@Composable
private fun darkColors(): ColorScheme {
    // The surfaces are the navy-tinted colors from res/values-night/colors.xml, assigned to the
    // same roles as in res/values-night/styles.xml. Zood blue has enough contrast on them to be
    // the primary color. Text on it is Zood navy (5.4:1), because white is only 1.8:1.
    val background = colorResource(R.color.background)
    val surface = colorResource(R.color.surface)
    val surfaceHigh = colorResource(R.color.surface_high)
    return darkColorScheme(
        primary = colorResource(R.color.zood_blue),
        onPrimary = colorResource(R.color.zood_navy),
        primaryContainer = Color(0xFF004D64),
        onPrimaryContainer = Color(0xFFBDE9FF),
        inversePrimary = Color(0xFF126682),
        secondary = Color(0xFFB4CAD6),
        onSecondary = Color(0xFF1F333C),
        secondaryContainer = Color(0xFF354A53),
        onSecondaryContainer = Color(0xFFD0E6F2),
        tertiary = Color(0xFFC6C2EA),
        onTertiary = Color(0xFF2F2D4D),
        tertiaryContainer = Color(0xFF454364),
        onTertiaryContainer = Color(0xFFE3DFFF),
        background = background,
        onBackground = colorResource(R.color.text_body),
        surface = background,
        onSurface = colorResource(R.color.text_body),
        surfaceVariant = colorResource(R.color.outline),
        onSurfaceVariant = colorResource(R.color.text_secondary),
        surfaceTint = colorResource(R.color.zood_blue),
        inverseSurface = Color(0xFFDFE3E7),
        inverseOnSurface = Color(0xFF2C3134),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = colorResource(R.color.text_tertiary),
        outlineVariant = colorResource(R.color.outline),
        scrim = Color(0xFF000000),
        surfaceBright = surfaceHigh,
        surfaceDim = background,
        surfaceContainerLowest = background,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surfaceHigh,
        surfaceContainerHighest = surfaceHigh,
    )
}

/**
 * ContentMaxWidth is the maximum width of forms, onboarding pages and the main screen's cards.
 * It's about the width of the largest phone, so it limits them only on larger screens, such as a
 * foldable's inner display.
 */
val ContentMaxWidth = 440.dp

private val montserrat = FontFamily(
    Font(R.font.montserrat_bold, FontWeight.Bold),
    Font(R.font.montserrat_extra_bold, FontWeight.ExtraBold),
)

private val defaults = Typography()

/**
 * typography assigns the Zood text styles in res/values/typography.xml to the Material 3 roles
 * with the same purpose. The other roles keep their defaults. Compose has no textAllCaps, so text
 * in the all-caps Button and Overline styles must be uppercased with allCaps.
 */
private val typography = Typography(
    // Zood.Headline4
    headlineLarge = defaults.headlineLarge.copy(
        fontFamily = montserrat,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 33.sp,
        letterSpacing = 0.sp,
    ),
    // Zood.Headline5: screen titles
    titleLarge = defaults.titleLarge.copy(
        fontFamily = montserrat,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 18.sp,
        lineHeight = 25.sp,
        letterSpacing = 0.sp,
    ),
    // Zood.Headline6
    titleSmall = defaults.titleSmall.copy(
        fontFamily = montserrat,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    ),
    // Zood.Body1
    bodyLarge = defaults.bodyLarge.copy(
        fontFamily = FontFamily.SansSerif,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
    ),
    // Zood.Body2
    bodyMedium = defaults.bodyMedium.copy(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.sp,
    ),
    // Zood.Caption
    bodySmall = defaults.bodySmall.copy(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    ),
    // Zood.Button
    labelLarge = defaults.labelLarge.copy(
        fontFamily = montserrat,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.sp,
    ),
    // Zood.Overline
    labelSmall = defaults.labelSmall.copy(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.sp,
    ),
)
