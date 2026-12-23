package xyz.zood.george.ui

import android.content.Context
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.zood.george.AuthenticationManager
import xyz.zood.george.CloudLogger
import xyz.zood.george.Constants
import xyz.zood.george.R
import xyz.zood.george.Utils
import xyz.zood.george.createAccount
import xyz.zood.george.generateUser

private enum class Step { Start, SignIn, Register }

// Alert is the content of an alert dialog. An Alert with a null title shows only the message.
private class Alert(val title: String?, val message: String)

// WelcomeScreen lets the user sign in or create an account. It calls onLoggedIn once the user is
// logged in.
@Composable
fun WelcomeScreen(onLoggedIn: () -> Unit) {
    val step = rememberSaveable { mutableStateOf(Step.Start) }
    BackHandler(enabled = step.value != Step.Start) {
        step.value = Step.Start
    }

    // safeDrawing includes display cutouts, which can be at the side of a foldable's inner
    // display.
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
    ) {
        AnimatedContent(
            targetState = step.value,
            transitionSpec = {
                // The forms slide in from the end, and back out to it.
                if (targetState == Step.Start) {
                    slideInHorizontally { width -> -width } togetherWith slideOutHorizontally { width -> width }
                } else {
                    slideInHorizontally { width -> width } togetherWith slideOutHorizontally { width -> -width }
                }
            },
            label = "welcome step",
        ) { current ->
            // Each step fills the screen's width, so the slide moves it fully off the screen. Its
            // content is centered and no wider than ContentMaxWidth.
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = ContentMaxWidth)) {
                    when (current) {
                        Step.Start -> StartPanel(
                            onRegister = { step.value = Step.Register },
                            onSignIn = { step.value = Step.SignIn },
                        )
                        Step.SignIn -> SignInForm(onLoggedIn)
                        Step.Register -> RegisterForm(onLoggedIn)
                    }
                }
            }
        }
    }
}

@Composable
private fun StartPanel(onRegister: () -> Unit, onSignIn: () -> Unit) {
    // The logo, title and instructions end at half the height, and the buttons are centered
    // between half and three quarters of the height.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight.value
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height((height * 0.5f).dp),
            verticalArrangement = Arrangement.Bottom,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(R.drawable.location_logo_113dp),
                contentDescription = null,
                modifier = Modifier.fillMaxWidth(0.2f),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.welcome_to_zood_location),
                style = MaterialTheme.typography.titleLarge,
                color = colorResource(R.color.text_primary),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 32.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.sign_in_or_register_a_new_account_to_get_started),
                style = MaterialTheme.typography.bodyMedium,
                color = colorResource(R.color.text_secondary),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 32.dp),
            )
            Spacer(Modifier.height(16.dp))
        }
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = (height * 0.5f).dp)
                .fillMaxWidth()
                .height((height * 0.25f).dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ZoodButton(stringResource(R.string.register), onClick = onRegister)
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onSignIn, modifier = Modifier.widthIn(min = 112.dp)) {
                Text(allCaps(stringResource(R.string.sign_in)))
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_zood_logo),
                contentDescription = stringResource(R.string.zood),
                modifier = Modifier.size(67.dp, 32.5.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.built_with_heartemoji_in_thousand_oaks),
                color = colorResource(R.color.text_tertiary),
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun SignInForm(onLoggedIn: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val focusManager = LocalFocusManager.current
    val autofill = LocalAutofillManager.current
    val username = rememberSaveable { mutableStateOf("") }
    // remember, not rememberSaveable, keeps the password out of the saved instance state.
    val password = remember { mutableStateOf("") }
    val usernameError = remember { mutableStateOf<String?>(null) }
    val passwordError = remember { mutableStateOf<String?>(null) }
    val working = remember { mutableStateOf(false) }
    val alert = remember { mutableStateOf<Alert?>(null) }

    val signIn = {
        focusManager.clearFocus()
        var valid = true
        if (username.value.isEmpty()) {
            usernameError.value = resources.getString(R.string.username_please_msg)
            valid = false
        }
        if (password.value.isEmpty()) {
            passwordError.value = resources.getString(R.string.password_missing_msg)
            valid = false
        }
        if (valid) {
            working.value = true
            // The password is used exactly as typed, because its bytes are a KDF input that must
            // match the ones used at registration.
            val name = trimLikeJava(username.value)
            AuthenticationManager.get().logIn(context, name, password.value) { err, detail ->
                working.value = false
                if (err == AuthenticationManager.Error.None) {
                    // Lets a password manager offer to save the username and password.
                    if (autofill != null) {
                        autofill.commit()
                    }
                    onLoggedIn()
                } else if (err == AuthenticationManager.Error.UserNotFound) {
                    usernameError.value = resources.getString(R.string.unknown_username)
                } else if (err == AuthenticationManager.Error.IncorrectPassword) {
                    passwordError.value = resources.getString(R.string.incorrect_password)
                } else {
                    alert.value = loginErrorAlert(context, err, detail)
                }
            }
        }
    }

    Form(
        title = stringResource(R.string.sign_in),
        subtitle = stringResource(R.string.sign_in_welcome_back_msg),
        subtitleAlign = TextAlign.Center,
    ) {
        FormField(
            value = username,
            error = usernameError,
            label = stringResource(R.string.username),
            contentType = ContentType.Username,
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Next,
            onGo = {},
        )
        PasswordField(
            value = password,
            error = passwordError,
            contentType = ContentType.Password,
            imeAction = ImeAction.Go,
            onGo = signIn,
        )
        Spacer(Modifier.height(32.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            Box(Modifier.align(Alignment.CenterEnd)) {
                ZoodButton(stringResource(R.string.sign_in), onClick = signIn)
            }
        }
    }

    if (working.value) {
        WorkingDialog()
    }
    AlertDialogFor(alert)
}

@Composable
private fun RegisterForm(onLoggedIn: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val focusManager = LocalFocusManager.current
    val autofill = LocalAutofillManager.current
    val scope = rememberCoroutineScope()
    val username = rememberSaveable { mutableStateOf("") }
    // remember, not rememberSaveable, keeps the password out of the saved instance state.
    val password = remember { mutableStateOf("") }
    val email = rememberSaveable { mutableStateOf("") }
    val usernameError = remember { mutableStateOf<String?>(null) }
    val passwordError = remember { mutableStateOf<String?>(null) }
    val emailError = remember { mutableStateOf<String?>(null) }
    val working = remember { mutableStateOf(false) }
    val alert = remember { mutableStateOf<Alert?>(null) }

    val register = {
        focusManager.clearFocus()
        var valid = true
        val usernameProblem = Utils.getInvalidUsernameReason(username.value)
        if (usernameProblem != 0) {
            usernameError.value = resources.getString(usernameProblem)
            valid = false
        }
        if (password.value.length < Constants.PASSWORD_TEXT_MIN_LENGTH) {
            passwordError.value = resources.getString(R.string.too_short)
            valid = false
        }
        var emailAddress: String? = null
        val trimmedEmail = trimLikeJava(email.value)
        if (trimmedEmail.isNotEmpty()) {
            if (Utils.isValidEmail(trimmedEmail)) {
                emailAddress = trimmedEmail
            } else {
                emailError.value = resources.getString(R.string.invalid_address)
                valid = false
            }
        }

        if (valid) {
            working.value = true
            // The username and password are used exactly as typed.
            val name = username.value
            val pw = password.value
            scope.launch {
                // Generating the keys stretches the password, which takes a few seconds.
                val problem = withContext(Dispatchers.IO) {
                    val user = generateUser(context, name, pw, emailAddress)
                    if (user == null) {
                        resources.getString(R.string.unknown_user_generation_error_msg)
                    } else {
                        createAccount(context, user)
                    }
                }
                if (problem != null) {
                    working.value = false
                    alert.value = Alert(null, problem)
                } else {
                    AuthenticationManager.get().logIn(context, name, pw) { err, detail ->
                        working.value = false
                        if (err == AuthenticationManager.Error.None) {
                            // Lets a password manager offer to save the new account.
                            if (autofill != null) {
                                autofill.commit()
                            }
                            onLoggedIn()
                        } else {
                            alert.value = loginErrorAlert(context, err, detail)
                        }
                    }
                }
            }
        }
    }

    Form(
        title = stringResource(R.string.register),
        subtitle = stringResource(R.string.register_subtitle_msg),
        subtitleAlign = TextAlign.Start,
    ) {
        FormField(
            value = username,
            error = usernameError,
            label = stringResource(R.string.username),
            contentType = ContentType.NewUsername,
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Next,
            onGo = {},
        )
        PasswordField(
            value = password,
            error = passwordError,
            contentType = ContentType.NewPassword,
            imeAction = ImeAction.Next,
            onGo = {},
        )
        FormField(
            value = email,
            error = emailError,
            label = stringResource(R.string.email_hint_msg),
            contentType = ContentType.EmailAddress,
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Go,
            onGo = register,
        )
        Spacer(Modifier.height(32.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            Box(Modifier.align(Alignment.CenterEnd)) {
                ZoodButton(stringResource(R.string.register), onClick = register)
            }
        }
    }

    if (working.value) {
        WorkingDialog()
    }
    AlertDialogFor(alert)
}

// Form lays out the sign in and register forms: the logo, a title and a subtitle above the
// fields, centered on the screen. It scrolls when the keyboard leaves too little room.
@Composable
private fun Form(title: String, subtitle: String, subtitleAlign: TextAlign, fields: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(vertical = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(R.drawable.location_logo_113dp),
                contentDescription = null,
                modifier = Modifier.fillMaxWidth(0.2f),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = colorResource(R.color.text_primary),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = subtitleAlign,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
            )
            fields()
        }
    }
}

// FormField is a text field of the sign in and register forms. Typing clears its error.
// contentType is the field's autofill type, which password managers use.
@Composable
private fun FormField(
    value: MutableState<String>,
    error: MutableState<String?>,
    label: String,
    contentType: ContentType,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    onGo: () -> Unit,
) {
    val errorText = error.value
    var supportingText: (@Composable () -> Unit)? = null
    if (errorText != null) {
        supportingText = { Text(errorText) }
    }
    OutlinedTextField(
        value = value.value,
        onValueChange = {
            value.value = it
            error.value = null
        },
        label = { Text(label) },
        isError = errorText != null,
        supportingText = supportingText,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = keyboardType,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(onGo = { onGo() }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, top = 16.dp, end = 24.dp)
            .semantics { this.contentType = contentType },
    )
}

// PasswordField is a FormField for a password, with a button that shows or hides it.
@Composable
private fun PasswordField(
    value: MutableState<String>,
    error: MutableState<String?>,
    contentType: ContentType,
    imeAction: ImeAction,
    onGo: () -> Unit,
) {
    val visible = remember { mutableStateOf(false) }
    val errorText = error.value
    var supportingText: (@Composable () -> Unit)? = null
    if (errorText != null) {
        supportingText = { Text(errorText) }
    }
    val transformation: VisualTransformation
    val toggleIcon: Int
    if (visible.value) {
        transformation = VisualTransformation.None
        toggleIcon = R.drawable.ic_visibility_off_24dp
    } else {
        transformation = PasswordVisualTransformation()
        toggleIcon = R.drawable.ic_visibility_24dp
    }
    OutlinedTextField(
        value = value.value,
        onValueChange = {
            value.value = it
            error.value = null
        },
        label = { Text(stringResource(R.string.password)) },
        isError = errorText != null,
        supportingText = supportingText,
        singleLine = true,
        visualTransformation = transformation,
        trailingIcon = {
            IconButton(onClick = { visible.value = !visible.value }) {
                Icon(painterResource(toggleIcon), contentDescription = stringResource(R.string.password))
            }
        },
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(onGo = { onGo() }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, top = 16.dp, end = 24.dp)
            .semantics { this.contentType = contentType },
    )
}

// WorkingDialog is shown while signing in or creating an account. It can't be dismissed.
@Composable
private fun WorkingDialog() {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.widthIn(max = 280.dp),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.reticulating_primes_ellipsis),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun AlertDialogFor(alert: MutableState<Alert?>) {
    val current = alert.value
    if (current == null) {
        return
    }
    var title: (@Composable () -> Unit)? = null
    if (current.title != null) {
        title = { Text(current.title) }
    }
    AlertDialog(
        onDismissRequest = { alert.value = null },
        title = title,
        text = { Text(current.message) },
        confirmButton = {
            TextButton(onClick = { alert.value = null }) {
                Text(stringResource(R.string.ok))
            }
        },
    )
}

// loginErrorAlert returns the alert for a failed login.
private fun loginErrorAlert(context: Context, err: AuthenticationManager.Error, detail: String?): Alert {
    when (err) {
        AuthenticationManager.Error.AuthenticationChallengeFailed -> {
            var msg = detail
            if (msg == null) {
                msg = context.getString(R.string.unknown_error_completing_challenge_response_msg)
            }
            return Alert(context.getString(R.string.login_failed), msg)
        }
        AuthenticationManager.Error.DatabaseBackupDecryptionFailed ->
            return Alert(null, "Unable to restore profile. Did your symmetric key change?")
        AuthenticationManager.Error.DatabaseBackupParsingFailed ->
            return Alert(null, "Unable to decode your profile")
        AuthenticationManager.Error.DatabaseRestoreFailed ->
            return Alert(null, "Unable to rebuild your profile. This is a bug and it has been reported to our engineers.")
        AuthenticationManager.Error.AuthenticationChallengeCreationFailed ->
            return Alert(null, "Unable to start log in process: $detail")
        AuthenticationManager.Error.IncorrectPassword ->
            return Alert(null, context.getString(R.string.incorrect_password))
        AuthenticationManager.Error.MalformedAuthenticationChallengeResponse ->
            return Alert(null, "Server returned a malformed authentication challenge. Try again later, and contact support if the problem persists.")
        AuthenticationManager.Error.MalformedDatabaseBackupResponse ->
            return Alert(null, "The server returned a malformed response when retrieving your profile. Try again later, and if it still fails, contact support.")
        AuthenticationManager.Error.MalformedLoginResponse ->
            return Alert(null, "The server returned a malformed login response. Try again later, and if it continues, contact support.")
        AuthenticationManager.Error.MalformedServerKeyResponse ->
            return alertFromResources(context, 0, R.string.server_key_retrieval_bad_response_msg)
        AuthenticationManager.Error.NetworkErrorCompletingAuthenticationChallenge ->
            return alertFromResources(context, R.string.network_error, R.string.login_failure_network_msg)
        AuthenticationManager.Error.NetworkErrorRetrievingDatabaseBackup ->
            return alertFromResources(context, R.string.login_failed, R.string.network_failure_profile_restore_msg)
        AuthenticationManager.Error.NetworkErrorRetrievingServerKey ->
            return alertFromResources(context, 0, R.string.server_key_retrieval_network_error_msg)
        AuthenticationManager.Error.NullPasswordHash -> {
            CloudLogger.log("Password was null")
            return alertFromResources(context, R.string.unexpected_error, R.string.null_password_hash_msg)
        }
        AuthenticationManager.Error.OutdatedClient ->
            return Alert(null, "This version of Pijun is too old. Update to the latest version then try logging in again.")
        AuthenticationManager.Error.UserNotFound ->
            return Alert(null, context.getString(R.string.unknown_username))
        AuthenticationManager.Error.UnknownErrorRetrievingDatabaseBackup ->
            return alertFromResources(context, R.string.login_failed, R.string.unknown_failure_profile_restore_msg)
        AuthenticationManager.Error.UnknownErrorRetrievingServerKey ->
            return alertFromResources(context, 0, R.string.server_key_retrieval_unknown_error_msg)
        AuthenticationManager.Error.UnknownPasswordHashAlgorithm ->
            return alertFromResources(context, 0, R.string.unknown_password_hash_algorithm_msg)
        AuthenticationManager.Error.SymmetricKeyDecryptionFailed ->
            return alertFromResources(context, R.string.login_failed, R.string.symmetric_key_unwrap_failure_msg)
        else ->
            return Alert(null, "Unknown error")
    }
}

// alertFromResources returns an Alert built from string resources. A titleId of 0 means no title.
private fun alertFromResources(context: Context, @StringRes titleId: Int, @StringRes msgId: Int): Alert {
    var title: String? = null
    if (titleId != 0) {
        title = context.getString(titleId)
    }
    return Alert(title, context.getString(msgId))
}

/**
 * trimLikeJava removes the characters at or below U+0020 from both ends of s, as Java's
 * String.trim does. Kotlin's trim also removes other Unicode spaces, such as no-break spaces,
 * which would change the username the app sends.
 */
fun trimLikeJava(s: String): String {
    return s.trim { it <= ' ' }
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WelcomeScreenPreview() {
    ZoodTheme {
        WelcomeScreen(onLoggedIn = {})
    }
}
