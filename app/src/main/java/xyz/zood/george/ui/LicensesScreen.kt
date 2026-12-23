package xyz.zood.george.ui

import android.content.res.Configuration
import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import xyz.zood.george.R

// Library is an open source library in the app, and the raw resource that holds its license.
class Library(val name: String, @RawRes val licenseId: Int)

/**
 * libraries lists the app's dependencies and the open source projects they bring in. The
 * AndroidX libraries that the app doesn't use directly, and annotation-only jars, are under
 * Apache 2.0 and aren't listed. A license that requires the copyright notice to ship with the app
 * has a file of its own.
 */
val libraries = listOf(
    Library("Android Image Cropper", R.raw.apache2),
    Library("Android SDK", R.raw.apache2),
    Library("AndroidX Activity", R.raw.apache2),
    Library("AndroidX Appcompat", R.raw.apache2),
    Library("AndroidX Compose", R.raw.apache2),
    Library("AndroidX Core", R.raw.apache2),
    Library("AndroidX Lifecycle", R.raw.apache2),
    Library("AndroidX Navigation", R.raw.apache2),
    Library("AndroidX Work", R.raw.apache2),
    Library("Firebase Messaging", R.raw.apache2),
    Library("gson", R.raw.apache2),
    Library("Guava: Google Core Libraries for Java", R.raw.apache2),
    Library("Kotlin Coroutines", R.raw.apache2),
    Library("Kotlin Serialization", R.raw.apache2),
    Library("Kotlin Standard Library", R.raw.apache2),
    Library("libsodium", R.raw.libsodium),
    Library("MapLibre Android Gestures", R.raw.maplibre_gestures),
    Library("MapLibre Android Plugins", R.raw.maplibre_plugins),
    Library("MapLibre Java (GeoJSON, Turf)", R.raw.maplibre_java),
    Library("MapLibre Native", R.raw.maplibre_native),
    Library("Material Components for Android", R.raw.apache2),
    Library("OkHttp", R.raw.apache2),
    Library("Okio", R.raw.apache2),
    Library("Retrofit", R.raw.apache2),
    Library("Timber", R.raw.apache2),
)

// LicensesScreen lists the open source libraries in the app. Tapping one calls onShowLicense with
// the library's index in libraries.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit, onShowLicense: (library: Int) -> Unit) {
    // The background extends to the screen's edges, and the content is inset to stay out of
    // display cutouts and landscape navigation bars.
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.licenses)) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_back_24dp),
                        contentDescription = stringResource(R.string.back),
                    )
                }
            },
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = stringResource(R.string.zood_license),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
            )
            HorizontalDivider()
            for (i in 0 until libraries.size) {
                ListItem(
                    headlineContent = { Text(libraries[i].name) },
                    modifier = Modifier.clickable { onShowLicense(i) },
                )
            }
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LicensesScreenPreview() {
    ZoodTheme {
        LicensesScreen(onBack = {}, onShowLicense = {})
    }
}
