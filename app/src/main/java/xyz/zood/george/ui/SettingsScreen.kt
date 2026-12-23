package xyz.zood.george.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import xyz.zood.george.App
import xyz.zood.george.AuthenticationManager
import xyz.zood.george.FriendshipManager
import xyz.zood.george.L
import xyz.zood.george.Prefs
import xyz.zood.george.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// SettingsScreen shows the user's profile and the app's settings. It calls onCropAvatar with the
// photo the user picked or took for a new avatar.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onShowLicenses: () -> Unit,
    onCropAvatar: (Uri) -> Unit,
    onDeleteAccount: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = Prefs.get(context)
    var username = prefs.username
    if (username == null) {
        // username is null only in previews, because the app shows this screen only when it's
        // logged in.
        username = "zood"
    }

    val showPhotoMenu = remember { mutableStateOf(false) }
    val showThemeDialog = remember { mutableStateOf(false) }
    val showAboutDialog = rememberSaveable { mutableStateOf(false) }
    val showLogOutDialog = rememberSaveable { mutableStateOf(false) }
    // photoPath is the file for the camera's photo. It's saved state, because the activity can
    // be recreated while the camera app is open.
    val photoPath = rememberSaveable { mutableStateOf("") }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            onCropAvatar(uri)
        }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) {
            onCropAvatar(Uri.fromFile(File(photoPath.value)))
        }
    }
    val startImagePicker = {
        val request = PickVisualMediaRequest.Builder()
            .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly)
            .build()
        pickImage.launch(request)
    }

    // The background extends to the screen's edges, and the content is inset to stay out of
    // display cutouts and landscape navigation bars.
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.settings)) },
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
            // The Box anchors the photo menu to the profile row.
            Box {
                ListItem(
                    headlineContent = { Text(username) },
                    supportingContent = { Text(stringResource(R.string.tap_to_change_avatar)) },
                    leadingContent = { Avatar(username, 56.dp, isMe = true) },
                    modifier = Modifier.clickable {
                        val hasCamera = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
                        if (hasCamera) {
                            showPhotoMenu.value = true
                        } else {
                            startImagePicker()
                        }
                    },
                )
                DropdownMenu(
                    expanded = showPhotoMenu.value,
                    onDismissRequest = { showPhotoMenu.value = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.camera)) },
                        onClick = {
                            showPhotoMenu.value = false
                            try {
                                val file = newPhotoFile(context)
                                photoPath.value = file.absolutePath
                                val uri = FileProvider.getUriForFile(context, "xyz.zood.george.fileprovider", file)
                                takePhoto.launch(uri)
                            } catch (t: Throwable) {
                                L.w("Unable to start the camera", t)
                            }
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.images)) },
                        onClick = {
                            showPhotoMenu.value = false
                            startImagePicker()
                        },
                    )
                }
            }
            HorizontalDivider()
            SettingsRow(
                icon = R.drawable.ic_dark_mode_24dp,
                title = stringResource(R.string.theme),
                subtitle = stringResource(themeNameId(prefs.nightMode)),
                onClick = { showThemeDialog.value = true },
            )
            SettingsRow(
                icon = R.drawable.ic_outlined_privacy_tip_24dp,
                title = stringResource(R.string.privacy_policy),
                subtitle = null,
                onClick = {
                    val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.zood.xyz/privacy/mobile-apps"))
                    context.startActivity(i)
                },
            )
            SettingsRow(
                icon = R.drawable.ic_info_24dp,
                title = stringResource(R.string.about),
                subtitle = versionText(context),
                onClick = { showAboutDialog.value = true },
            )
            SettingsRow(
                icon = R.drawable.ic_person_add_24dp,
                title = stringResource(R.string.invite_a_friend),
                subtitle = null,
                onClick = { FriendshipManager.inviteFriend(context) },
            )
            SettingsRow(
                icon = R.drawable.ic_logout_24dp,
                title = stringResource(R.string.log_out),
                subtitle = null,
                onClick = { showLogOutDialog.value = true },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.delete_account)) },
                leadingContent = { Icon(painterResource(R.drawable.ic_delete_24dp), contentDescription = null) },
                colors = ListItemDefaults.colors(
                    headlineColor = MaterialTheme.colorScheme.error,
                    leadingIconColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier.clickable(onClick = onDeleteAccount),
            )
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }

    if (showThemeDialog.value) {
        ThemeDialog(onDismiss = { showThemeDialog.value = false })
    }
    if (showAboutDialog.value) {
        AlertDialog(
            onDismissRequest = { showAboutDialog.value = false },
            title = { Text(stringResource(R.string.app_name)) },
            text = { Text(versionText(context)) },
            confirmButton = {
                TextButton(onClick = { showAboutDialog.value = false }) {
                    Text(stringResource(R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAboutDialog.value = false
                    onShowLicenses()
                }) {
                    Text(stringResource(R.string.licenses))
                }
            },
        )
    }
    if (showLogOutDialog.value) {
        AlertDialog(
            onDismissRequest = { showLogOutDialog.value = false },
            text = { Text(stringResource(R.string.confirm_log_out_msg)) },
            confirmButton = {
                TextButton(onClick = {
                    showLogOutDialog.value = false
                    val activity = context as Activity
                    AuthenticationManager.get().logOut(context) { activity.finish() }
                }) {
                    Text(stringResource(R.string.log_out))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogOutDialog.value = false }) {
                    Text(stringResource(R.string.no))
                }
            },
        )
    }
}

@Composable
private fun SettingsRow(@DrawableRes icon: Int, title: String, subtitle: String?, onClick: () -> Unit) {
    var supporting: (@Composable () -> Unit)? = null
    if (subtitle != null) {
        supporting = { Text(subtitle) }
    }
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = supporting,
        leadingContent = { Icon(painterResource(icon), contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

// themeModes are the theme choices, in the theme dialog's order.
private val themeModes = listOf(
    AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
    AppCompatDelegate.MODE_NIGHT_NO,
    AppCompatDelegate.MODE_NIGHT_YES,
)

private fun themeNameId(mode: Int): Int {
    when (mode) {
        AppCompatDelegate.MODE_NIGHT_NO -> return R.string.theme_light
        AppCompatDelegate.MODE_NIGHT_YES -> return R.string.theme_dark
        else -> return R.string.theme_system_default
    }
}

// ThemeDialog lets the user pick the system, light or dark theme. Picking one applies it and
// closes the dialog.
@Composable
private fun ThemeDialog(onDismiss: () -> Unit) {
    val prefs = Prefs.get(LocalContext.current)
    val current = prefs.nightMode
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.theme)) },
        text = {
            Column {
                for (mode in themeModes) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = mode == current,
                                role = Role.RadioButton,
                                onClick = {
                                    // Close the dialog first. Applying a new theme recreates
                                    // the activity.
                                    onDismiss()
                                    if (mode != current) {
                                        prefs.nightMode = mode
                                        App.applyNightMode(mode)
                                    }
                                },
                            )
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = mode == current, onClick = null)
                        Spacer(Modifier.width(16.dp))
                        Text(stringResource(themeNameId(mode)))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

// versionText returns the app's version, such as "Version 0.68 (build 68)".
private fun versionText(context: Context): String {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    return context.getString(R.string.app_version_msg, info.versionName, info.longVersionCode)
}

// newPhotoFile creates a file for the camera app to save a new avatar photo in.
private fun newPhotoFile(context: Context): File {
    val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val storageDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
    return File.createTempFile(timeStamp, ".jpg", storageDir)
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SettingsScreenPreview() {
    ZoodTheme {
        SettingsScreen(onBack = {}, onShowLicenses = {}, onCropAvatar = {}, onDeleteAccount = {})
    }
}
