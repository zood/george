package xyz.zood.george.ui

import android.content.Context
import androidx.annotation.WorkerThread
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.Response
import xyz.zood.george.FriendshipManager
import xyz.zood.george.L
import xyz.zood.george.R
import xyz.zood.george.Utils
import xyz.zood.george.api.OscarClient
import xyz.zood.george.api.SearchUserResult
import xyz.zood.george.crypto.KeyPair
import xyz.zood.george.database.DB
import java.io.IOException
import java.util.Locale

/**
 * AddFriendScreen starts sharing the user's location with another account. As the user types a
 * username, it shows whether the account exists. It calls onClose when the user goes back or
 * adds the friend.
 */
@Composable
fun AddFriendScreen(accessToken: String, keyPair: KeyPair, onClose: () -> Unit) {
    val context = LocalContext.current
    val friendshipManager = remember {
        FriendshipManager(context, DB.get(), OscarClient.getQueue(context), accessToken, keyPair)
    }
    val text = rememberSaveable { mutableStateOf("") }
    // usernameExists is null until the check for the typed username finishes.
    val usernameExists = remember { mutableStateOf<Boolean?>(null) }
    val errorMessage = rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    // fieldFocused and addButton keep the Add friend button above the keyboard while the field
    // has focus.
    val fieldFocused = remember { mutableStateOf(false) }
    val addButton = remember { BringIntoViewRequester() }

    val username = trimLikeJava(text.value).lowercase(Locale.US)
    LaunchedEffect(username) {
        usernameExists.value = null
        if (username.isNotEmpty()) {
            if (Utils.isValidUsername(username)) {
                // A new username cancels this effect, so a late result is never applied to a
                // different username.
                usernameExists.value = withContext(Dispatchers.IO) {
                    userExists(accessToken, username)
                }
            } else {
                usernameExists.value = false
            }
        }
    }

    var trailingIcon: (@Composable () -> Unit)? = null
    if (usernameExists.value == true) {
        trailingIcon = {
            Icon(
                painter = painterResource(R.drawable.ic_check_black_24dp),
                contentDescription = null,
                tint = colorResource(R.color.zood_green),
            )
        }
    } else if (usernameExists.value == false) {
        trailingIcon = {
            Icon(
                painter = painterResource(R.drawable.ic_close_black_24dp),
                contentDescription = null,
                tint = colorResource(R.color.zood_red_light),
            )
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .imePadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
    ) {
        ScreenHeader(stringResource(R.string.friends), onClose)
        // The form is centered between the header and the invite button, and scrolls when the
        // keyboard leaves too little room. The Column is at least as tall as the space, and
        // SpaceBetween puts equal gaps around the form.
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            // The space shrinks as the keyboard opens. Bringing the button into view each time
            // keeps the field and the button above the keyboard. Otherwise only the field scrolls
            // into view, and on a short screen the keyboard covers the button.
            LaunchedEffect(maxHeight, fieldFocused.value) {
                if (fieldFocused.value) {
                    addButton.bringIntoView()
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Spacer(Modifier.height(0.dp))
                Column(
                    modifier = Modifier.widthIn(max = ContentMaxWidth),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(52.dp))
                    Image(
                        painter = painterResource(R.drawable.add_friends),
                        contentDescription = null,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth(0.7f),
                    )
                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = stringResource(R.string.share_your_location_with_a_new_friend),
                        style = MaterialTheme.typography.titleSmall,
                        color = colorResource(R.color.text_primary),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(0.8f),
                    )
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(
                        value = text.value,
                        onValueChange = { text.value = it },
                        label = { Text(stringResource(R.string.username)) },
                        trailingIcon = trailingIcon,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        // KeyboardType.PasswordVisible turns off the keyboard's suggestions and
                        // learning, so it doesn't offer usernames typed before. "nm" hides the
                        // microphone key.
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.PasswordVisible,
                            imeAction = ImeAction.Done,
                            platformImeOptions = PlatformImeOptions("nm"),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 72.dp)
                            .onFocusChanged { state -> fieldFocused.value = state.isFocused },
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        modifier = Modifier.bringIntoViewRequester(addButton),
                        onClick = {
                            scope.launch {
                                val error = withContext(Dispatchers.IO) {
                                    addFriend(context, friendshipManager, username)
                                }
                                if (error == null) {
                                    onClose()
                                } else {
                                    errorMessage.value = error
                                }
                            }
                        },
                        enabled = usernameExists.value == true,
                    ) {
                        Text(stringResource(R.string.add_friend))
                    }
                }
                TextButton(
                    onClick = { FriendshipManager.inviteFriend(context) },
                    modifier = Modifier.padding(vertical = 16.dp),
                ) {
                    Text(allCaps(stringResource(R.string.invite_a_friend)))
                }
            }
        }
    }

    val error = errorMessage.value
    if (error != null) {
        AlertDialog(
            onDismissRequest = { errorMessage.value = null },
            title = { Text(stringResource(R.string.error)) },
            text = { Text(error) },
            confirmButton = {
                TextButton(onClick = { errorMessage.value = null }) {
                    Text(stringResource(R.string.ok))
                }
            },
        )
    }
}

/**
 * userExists reports whether an account named username exists, or returns null if the check
 * failed. An account found on the server is added to the database with the public key the
 * server returned (trust on first use).
 */
@WorkerThread
private fun userExists(accessToken: String, username: String): Boolean? {
    val db = DB.get()
    if (db.getUser(username) != null) {
        return true
    }

    val response: Response<SearchUserResult>
    try {
        response = OscarClient.newInstance(accessToken).searchForUser(username).execute()
    } catch (_: IOException) {
        L.w("network error checking for user existence")
        return null
    }
    if (!response.isSuccessful) {
        return false
    }
    val result = response.body()
    if (result == null) {
        L.w("Received a null result checking for user validity")
        return null
    }

    // The result must be for the requested username. Gson leaves result.username uninitialized
    // when the response omits it.
    var resultUsername = ""
    try {
        resultUsername = result.username
    } catch (_: UninitializedPropertyAccessException) {
        // The empty resultUsername fails the comparison below.
    }
    if (username != resultUsername) {
        L.w("Received a SearchUserResult with a mismatched username. Have '$username', but got '$resultUsername'")
        return null
    }
    try {
        db.addUser(result.id, result.username, result.publicKey)
    } catch (ex: DB.DBException) {
        L.e("Failed to add user '$username'", ex)
    }
    return true
}

// addFriend starts sharing with username. It returns null, or an error message for the user.
@WorkerThread
private fun addFriend(context: Context, friendshipManager: FriendshipManager, username: String): String? {
    var result = FriendshipManager.AddFriendResult.UserNotFound
    var extraInfo: String? = null
    // FriendshipManager.addFriend calls the listener before it returns.
    friendshipManager.addFriend(username) { r, extra ->
        result = r
        extraInfo = extra
    }
    return when (result) {
        FriendshipManager.AddFriendResult.Success -> null
        FriendshipManager.AddFriendResult.UserNotFound -> context.getString(R.string.unknown_error_getting_user_info)
        FriendshipManager.AddFriendResult.DatabaseError -> context.getString(R.string.database_error_msg, extraInfo)
        FriendshipManager.AddFriendResult.SharingGrantFailed -> context.getString(R.string.sharing_grant_failed_msg, extraInfo)
    }
}
