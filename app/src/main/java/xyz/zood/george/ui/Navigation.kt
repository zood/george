package xyz.zood.george.ui

import android.net.Uri
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import xyz.zood.george.Hex
import xyz.zood.george.Prefs
import xyz.zood.george.crypto.KeyPair
import xyz.zood.george.viewmodels.DeleteAccountViewModel

// These are the routes of MainActivity's screens. A route's arguments are path segments. Build
// the routes that take arguments with the *Route functions below.
const val ROUTE_ONBOARDING = "onboarding"
const val ROUTE_MAIN = "main"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_DELETE_ACCOUNT = "delete-account"
const val ROUTE_LICENSES = "licenses"
const val ROUTE_LICENSE_TEXT = "license-text/{library}"
const val ROUTE_ADD_FRIEND = "add-friend"
const val ROUTE_SAFETY_NUMBER = "safety-number/{username}/{publicKey}"
const val ROUTE_AVATAR_CROPPER = "avatar-cropper/{photo}"

// licenseTextRoute returns the route of the license of libraries[library].
fun licenseTextRoute(library: Int): String {
    return "license-text/$library"
}

fun safetyNumberRoute(friendUsername: String, friendPublicKey: ByteArray): String {
    return "safety-number/" + Uri.encode(friendUsername) + "/" + Hex.toHexString(friendPublicKey)
}

// avatarCropperRoute returns the cropper's route for a photo. The photo's URI is encoded, so its
// slashes stay in one path segment.
fun avatarCropperRoute(photo: Uri): String {
    return "avatar-cropper/" + Uri.encode(photo.toString())
}

// ZoodNavHost holds MainActivity's screens. A new screen slides in from the end edge and slides
// back out to it on back, and predictive back plays that transition during the gesture.
@Composable
fun ZoodNavHost(
    nav: NavHostController,
    startRoute: String,
    accessToken: String,
    keyPair: KeyPair,
) {
    NavHost(
        navController = nav,
        startDestination = startRoute,
        enterTransition = {
            slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start)
        },
        exitTransition = {
            slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start)
        },
        popEnterTransition = {
            slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End)
        },
        popExitTransition = {
            slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End)
        },
    ) {
        composable(ROUTE_ONBOARDING) {
            val context = LocalContext.current
            OnboardingScreen(
                onDone = {
                    Prefs.get(context).setShownOnboarding()
                    // The main screen replaces onboarding, so back doesn't return to it.
                    nav.navigate(ROUTE_MAIN) {
                        popUpTo(ROUTE_ONBOARDING) {
                            inclusive = true
                        }
                    }
                },
            )
        }
        composable(ROUTE_MAIN) {
            MainScreen(
                accessToken,
                keyPair,
                onShowSettings = { nav.navigate(ROUTE_SETTINGS) },
                onShowAddFriend = { nav.navigate(ROUTE_ADD_FRIEND) },
                onShowSafetyNumber = { username, publicKey ->
                    nav.navigate(safetyNumberRoute(username, publicKey))
                },
            )
        }
        composable(ROUTE_SETTINGS) {
            SettingsScreen(
                onBack = { nav.navigateUp() },
                onShowLicenses = { nav.navigate(ROUTE_LICENSES) },
                onCropAvatar = { photo -> nav.navigate(avatarCropperRoute(photo)) },
                onDeleteAccount = { nav.navigate(ROUTE_DELETE_ACCOUNT) },
            )
        }
        composable(ROUTE_DELETE_ACCOUNT) { entry ->
            // The view model is scoped to this back stack entry, so a deletion in progress
            // survives the activity being recreated.
            val viewModel = ViewModelProvider(entry).get(DeleteAccountViewModel::class.java)
            DeleteAccountScreen(viewModel, onBack = { nav.navigateUp() })
        }
        composable(ROUTE_AVATAR_CROPPER) { entry ->
            // avatarCropperRoute built this, so a missing value is a programming error.
            val photo = Uri.parse(entry.arguments!!.getString("photo")!!)
            AvatarCropperScreen(
                photo,
                onClose = {
                    // The cropper calls onClose after the avatar is saved. If the user went back
                    // before then, another navigateUp would leave Settings too.
                    if (nav.currentBackStackEntry == entry) {
                        nav.navigateUp()
                    }
                },
            )
        }
        composable(ROUTE_LICENSES) {
            LicensesScreen(
                onBack = { nav.navigateUp() },
                onShowLicense = { library -> nav.navigate(licenseTextRoute(library)) },
            )
        }
        composable(
            ROUTE_LICENSE_TEXT,
            arguments = listOf(navArgument("library") { type = NavType.IntType }),
        ) { entry ->
            val library = entry.arguments!!.getInt("library")
            LicenseTextScreen(libraries[library], onBack = { nav.navigateUp() })
        }
        composable(ROUTE_ADD_FRIEND) {
            AddFriendScreen(accessToken, keyPair, onClose = { nav.navigateUp() })
        }
        composable(ROUTE_SAFETY_NUMBER) { entry ->
            val args = entry.arguments!!
            // safetyNumberRoute built these, so a missing or bad value is a programming error.
            val friendUsername = args.getString("username")!!
            val friendPublicKeyHex = args.getString("publicKey")!!
            val friendPublicKey = Hex.toBytes(friendPublicKeyHex)!!
            val myUsername = Prefs.get(LocalContext.current).username
            if (myUsername == null) {
                throw RuntimeException("missing my username")
            }
            SafetyNumberScreen(
                myUsername = myUsername,
                myPublicKey = keyPair.publicKey,
                friendUsername = friendUsername,
                friendPublicKey = friendPublicKey,
                onBack = { nav.navigateUp() },
            )
        }
    }
}
