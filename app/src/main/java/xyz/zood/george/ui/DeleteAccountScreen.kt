package xyz.zood.george.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import xyz.zood.george.AuthenticationManager.DeleteAccountProblem
import xyz.zood.george.AuthenticationManager.DeleteAccountStep
import xyz.zood.george.R
import xyz.zood.george.viewmodels.DeleteAccountViewModel

// DeleteAccountScreen asks for the password and deletes the account, showing the progress of
// each step.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeleteAccountScreen(viewModel: DeleteAccountViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val running = viewModel.running.value
    val problem = viewModel.problem.value
    val fieldFocused = remember { mutableStateOf(false) }
    val deleteButton = remember { BringIntoViewRequester() }

    // Back does nothing during a deletion, so the screen stays to show the result.
    BackHandler(enabled = running) {}

    // The background extends to the screen's edges, and the content is inset to stay out of
    // display cutouts and landscape navigation bars.
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.delete_account)) },
            navigationIcon = {
                IconButton(onClick = onBack, enabled = !running) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_back_24dp),
                        contentDescription = stringResource(R.string.back),
                    )
                }
            },
        )
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            // The space shrinks as the keyboard opens. Bringing the delete button into view each
            // time keeps the field and the button above the keyboard.
            LaunchedEffect(maxHeight, fieldFocused.value) {
                if (fieldFocused.value) {
                    deleteButton.bringIntoView()
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier
                        .widthIn(max = ContentMaxWidth)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.delete_account_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.delete_account_msg),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    PasswordField(
                        value = viewModel.password.value,
                        onValueChange = { viewModel.onPasswordChange(it) },
                        incorrect = problem == DeleteAccountProblem.IncorrectPassword,
                        enabled = !running,
                        modifier = Modifier.onFocusChanged { state -> fieldFocused.value = state.isFocused },
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { viewModel.delete(context) },
                        enabled = !running && viewModel.password.value.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewRequester(deleteButton),
                    ) {
                        Text(stringResource(R.string.delete_account))
                    }
                    if (running || (problem != null && problem != DeleteAccountProblem.IncorrectPassword)) {
                        Spacer(Modifier.height(24.dp))
                        DeleteSteps(viewModel)
                    }
                    Spacer(Modifier.height(24.dp))
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                }
            }
        }
    }
}

// PasswordField is a password text field with a button that shows or hides the password.
@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    incorrect: Boolean,
    enabled: Boolean,
    modifier: Modifier,
) {
    val visible = remember { mutableStateOf(false) }
    var supportingText: (@Composable () -> Unit)? = null
    if (incorrect) {
        supportingText = { Text(stringResource(R.string.incorrect_password)) }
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
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        label = { Text(stringResource(R.string.password)) },
        isError = incorrect,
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
            imeAction = ImeAction.Done,
        ),
        modifier = modifier
            .fillMaxWidth()
            .semantics { this.contentType = ContentType.Password },
    )
}

private enum class StepStatus {
    Pending,
    Running,
    Done,
    Failed,
}

// DeleteSteps lists the deletion's steps, with a check for each finished step, a spinner for the
// running one and an error icon for a failed one, followed by the failure's message.
@Composable
private fun DeleteSteps(viewModel: DeleteAccountViewModel) {
    val running = viewModel.running.value
    // After a failure, step is the step that failed.
    val current = viewModel.step.value
    val steps = DeleteAccountStep.entries
    for (step in steps) {
        var status = StepStatus.Pending
        if (step.ordinal < current.ordinal) {
            status = StepStatus.Done
        } else if (step == current) {
            if (running) {
                status = StepStatus.Running
            } else {
                status = StepStatus.Failed
            }
        }
        val text = when (step) {
            DeleteAccountStep.CheckingPassword -> stringResource(R.string.checking_your_password)
            DeleteAccountStep.TellingFriends -> {
                val total = viewModel.friendsTotal.intValue
                if (total > 0) {
                    stringResource(R.string.telling_your_friends_progress, viewModel.friendsDone.intValue, total)
                } else {
                    stringResource(R.string.telling_your_friends)
                }
            }
            DeleteAccountStep.DeletingAccount -> stringResource(R.string.deleting_your_account)
        }
        StepRow(text, status)
    }

    val message = when (viewModel.problem.value) {
        DeleteAccountProblem.CheckingPasswordFailed -> R.string.delete_account_checking_password_failed_msg
        DeleteAccountProblem.TellingFriendsFailed -> R.string.delete_account_telling_friends_failed_msg
        DeleteAccountProblem.DeletingAccountFailed -> R.string.delete_account_deleting_failed_msg
        else -> 0
    }
    if (message != 0) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun StepRow(text: String, status: StepStatus) {
    var textColor = MaterialTheme.colorScheme.onBackground
    if (status == StepStatus.Pending) {
        textColor = MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 8.dp),
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            when (status) {
                StepStatus.Pending -> {}
                StepStatus.Running -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                StepStatus.Done -> StepIcon(R.drawable.ic_check_black_24dp, MaterialTheme.colorScheme.primary)
                StepStatus.Failed -> StepIcon(R.drawable.ic_error_24dp, MaterialTheme.colorScheme.error)
            }
        }
        Spacer(Modifier.width(16.dp))
        Text(text = text, style = MaterialTheme.typography.bodyLarge, color = textColor)
    }
}

@Composable
private fun StepIcon(@DrawableRes icon: Int, tint: Color) {
    Icon(painterResource(icon), contentDescription = null, tint = tint)
}
