package xyz.zood.george.ui

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.zood.george.R
import xyz.zood.george.SafetyNumber

/**
 * SafetyNumberScreen shows the safety number of the user and a friend, which is derived from both
 * public keys. If it matches the number on the friend's device, no one is intercepting their
 * encryption.
 */
@Composable
fun SafetyNumberScreen(
    myUsername: String,
    myPublicKey: ByteArray,
    friendUsername: String,
    friendPublicKey: ByteArray,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val safetyNumber = remember { mutableStateOf("") }
    LaunchedEffect(friendUsername) {
        // Deriving the number is slow, so it's done off the main thread.
        safetyNumber.value = withContext(Dispatchers.Default) {
            computeSafetyNumber(myUsername, myPublicKey, friendUsername, friendPublicKey)
        }
    }

    val shareTitle = stringResource(R.string.share_safety_number_via_ellipsis)
    val share = HeaderAction(R.drawable.ic_share_24dp, stringResource(R.string.share)) {
        if (safetyNumber.value.isNotEmpty()) {
            val msg = resources.getString(R.string.share_safety_number_msg, safetyNumber.value)
            val shareIntent = Intent(Intent.ACTION_SEND)
            shareIntent.type = "text/plain"
            shareIntent.putExtra(Intent.EXTRA_TEXT, msg)
            context.startActivity(Intent.createChooser(shareIntent, shareTitle))
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
    ) {
        ScreenHeader(stringResource(R.string.safety_number), onBack, share)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.safety_number_instructions_msg, friendUsername),
                style = MaterialTheme.typography.bodyLarge,
                color = colorResource(R.color.text_body),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(40.dp))
            Text(
                text = safetyNumber.value,
                fontFamily = FontFamily.Monospace,
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

// computeSafetyNumber returns the safety number of two users' public keys. It orders the keys by
// username, so both users get the same number in every version of the app.
private fun computeSafetyNumber(
    myUsername: String,
    myPublicKey: ByteArray,
    friendUsername: String,
    friendPublicKey: ByteArray,
): String {
    val firstKey: ByteArray
    val secondKey: ByteArray
    // On the JVM this is String.compareToIgnoreCase. Changing the order changes everyone's
    // safety numbers.
    if (friendUsername.compareTo(myUsername, ignoreCase = true) < 0) {
        firstKey = friendPublicKey
        secondKey = myPublicKey
    } else {
        firstKey = myPublicKey
        secondKey = friendPublicKey
    }
    val bytes = ByteArray(firstKey.size + secondKey.size)
    System.arraycopy(firstKey, 0, bytes, 0, firstKey.size)
    System.arraycopy(secondKey, 0, bytes, firstKey.size, secondKey.size)
    return SafetyNumber.toSafetyNumber(bytes, 4, "  ")
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SafetyNumberScreenPreview() {
    ZoodTheme {
        SafetyNumberScreen("alice", ByteArray(32), "bob", ByteArray(32) { 1 }, onBack = {})
    }
}
