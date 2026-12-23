package xyz.zood.george.ui

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.RawRes
import androidx.compose.foundation.background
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import xyz.zood.george.R
import java.io.IOException

// LicenseTextScreen shows the full text of a library's license, under a top bar with the
// library's name.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicenseTextScreen(library: Library, onBack: () -> Unit) {
    val context = LocalContext.current
    val text = remember(library.licenseId) { readLicense(context, library.licenseId) }
    // The background extends to the screen's edges, and the content is inset to stay out of
    // display cutouts and landscape navigation bars.
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
    ) {
        TopAppBar(
            title = { Text(library.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

// readLicense returns the text of a license file in res/raw. The files are about 10 KB, small
// enough to read on the main thread.
private fun readLicense(context: Context, @RawRes licenseId: Int): String {
    try {
        val bytes = context.resources.openRawResource(licenseId).use { it.readBytes() }
        return String(bytes, Charsets.UTF_8)
    } catch (ex: IOException) {
        val msg = ex.localizedMessage
        if (msg == null) {
            return ex.toString()
        }
        return msg
    }
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LicenseTextScreenPreview() {
    ZoodTheme {
        LicenseTextScreen(Library("libsodium", R.raw.libsodium), onBack = {})
    }
}
