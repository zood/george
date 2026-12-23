package xyz.zood.george
import android.content.Context
import androidx.annotation.AnyThread
import androidx.annotation.CheckResult
import androidx.annotation.UiThread
import androidx.annotation.WorkerThread
import com.google.firebase.messaging.FirebaseMessaging
import xyz.zood.george.api.AuthenticationChallenge
import xyz.zood.george.api.FinishedAuthenticationChallenge
import xyz.zood.george.api.OscarAPI
import xyz.zood.george.api.OscarClient
import xyz.zood.george.api.OscarError
import xyz.zood.george.api.UserComm
import xyz.zood.george.crypto.KeyPair
import xyz.zood.george.database.DB
import xyz.zood.george.database.FriendRecord
import xyz.zood.george.database.Snapshot
import xyz.zood.george.receiver.PassiveLocationReceiver
import xyz.zood.george.sodium.HashConfig
import xyz.zood.george.worker.BackupDatabaseWorker
import xyz.zood.george.worker.LocationWorker
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

/**
 * AuthenticationManager logs in by challenge and response with the server, logs out, and deletes
 * the account. The KDF inputs, which are the raw UTF-8 password bytes and the salt, algorithm and
 * limits as the server returns them, must stay byte-for-byte identical across clients.
 */
class AuthenticationManager private constructor() {

    enum class Error {
        AuthenticationChallengeCreationFailed,
        AuthenticationChallengeFailed,
        DatabaseBackupDecryptionFailed,
        DatabaseBackupParsingFailed,
        DatabaseRestoreFailed,
        IncorrectPassword,
        MalformedAuthenticationChallengeResponse,
        MalformedDatabaseBackupResponse,
        MalformedLoginResponse,
        MalformedServerKeyResponse,
        NetworkErrorCompletingAuthenticationChallenge,
        NetworkErrorRetrievingDatabaseBackup,
        NetworkErrorRetrievingServerKey,
        None,
        NullPasswordHash,
        OutdatedClient,
        Unknown,
        UnknownErrorRetrievingDatabaseBackup,
        UnknownErrorRetrievingServerKey,
        UnknownPasswordHashAlgorithm,
        UserNotFound,
        SymmetricKeyDecryptionFailed,
    }

    private val listeners = CopyOnWriteArrayList<WeakReference<Listener>>()

    @AnyThread
    fun logIn(ctx: Context, username: String, password: String, watcher: LoginWatcher?) {
        App.runInBackground { performLogIn(ctx, username, password, watcher) }
    }

    @WorkerThread
    private fun performLogIn(ctx: Context, username: String, password: String, watcher: LoginWatcher?) {
        var api = OscarClient.newInstance(null)

        val unlock = unlockChallenge(api, username, password)
        if (unlock.error != Error.None) {
            notifyLoginWatchers(unlock.error, unlock.errorDetail, watcher)
            return
        }
        val authChallenge = unlock.challenge
        val passwordHash = unlock.passwordHash
        val secretKey = unlock.secretKey

        // grab the server's public key
        val pubKeyResp = try {
            api.getServerPublicKey().execute()
        } catch (_: IOException) {
            notifyLoginWatchers(Error.NetworkErrorRetrievingServerKey, null, watcher)
            return
        }
        if (!pubKeyResp.isSuccessful) {
            notifyLoginWatchers(Error.UnknownErrorRetrievingServerKey, null, watcher)
            return
        }
        val srvrPubKeyResp = pubKeyResp.body()
        if (srvrPubKeyResp == null) {
            notifyLoginWatchers(Error.MalformedServerKeyResponse, null, watcher)
            return
        }
        val pubKey = srvrPubKeyResp.publicKey
        if (pubKey == null) {
            notifyLoginWatchers(Error.MalformedServerKeyResponse, null, watcher)
            return
        }

        val finishedChallenge = FinishedAuthenticationChallenge()
        finishedChallenge.challenge = Sodium.publicKeyEncrypt(authChallenge.challenge, pubKey, secretKey)
        finishedChallenge.creationDate = Sodium.publicKeyEncrypt(authChallenge.creationDate, pubKey, secretKey)
        val completeChallengeResp = try {
            api.completeAuthenticationChallenge(username, finishedChallenge).execute()
        } catch (_: IOException) {
            notifyLoginWatchers(Error.NetworkErrorCompletingAuthenticationChallenge, null, watcher)
            return
        }
        if (!completeChallengeResp.isSuccessful) {
            val err = OscarError.fromResponse(completeChallengeResp)
            var errMsg: String? = null
            if (err != null) {
                errMsg = err.toString()
            }
            notifyLoginWatchers(Error.AuthenticationChallengeFailed, errMsg, watcher)
            return
        }

        val loginResponse = completeChallengeResp.body()
        if (loginResponse == null) {
            notifyLoginWatchers(Error.MalformedLoginResponse, null, watcher)
            return
        }
        val userId = loginResponse.id
        val accessToken = loginResponse.accessToken
        val wrappedSymmetricKey = loginResponse.wrappedSymmetricKey
        val wrappedSymmetricKeyNonce = loginResponse.wrappedSymmetricKeyNonce
        if (userId == null || accessToken == null || wrappedSymmetricKey == null || wrappedSymmetricKeyNonce == null) {
            notifyLoginWatchers(Error.MalformedLoginResponse, null, watcher)
            return
        }
        val symmetricKey = Sodium.symmetricKeyDecrypt(wrappedSymmetricKey, wrappedSymmetricKeyNonce, passwordHash)
        if (symmetricKey == null) {
            notifyLoginWatchers(Error.SymmetricKeyDecryptionFailed, null, watcher)
            return
        }

        // retrieve and restore the database backup
        api = OscarClient.newInstance(accessToken)
        val dbResponse = try {
            api.getDatabaseBackup().execute()
        } catch (_: IOException) {
            notifyLoginWatchers(Error.NetworkErrorRetrievingDatabaseBackup, null, watcher)
            return
        }
        if (!dbResponse.isSuccessful) {
            val err = OscarError.fromResponse(dbResponse)
            if (err == null || err.code != OscarError.ERROR_BACKUP_NOT_FOUND) {
                notifyLoginWatchers(Error.UnknownErrorRetrievingDatabaseBackup, null, watcher)
                return
            }
            // If we get here, that means no backup was found. It's weird, but not strictly wrong.
        } else {
            val encSnapshot = dbResponse.body()
            if (encSnapshot == null) {
                notifyLoginWatchers(Error.MalformedDatabaseBackupResponse, null, watcher)
                return
            }
            val jsonDb = Sodium.symmetricKeyDecrypt(encSnapshot.cipherText, encSnapshot.nonce, symmetricKey)
            if (jsonDb == null) {
                notifyLoginWatchers(Error.DatabaseBackupDecryptionFailed, null, watcher)
                return
            }
            // restore the database
            val snapshot: Snapshot? = Snapshot.fromJson(jsonDb)
            if (snapshot == null) {
                notifyLoginWatchers(Error.DatabaseBackupParsingFailed, null, watcher)
                return
            }
            if (snapshot.schemaVersion > DB.get().getSchemaVersion()) {
                notifyLoginWatchers(Error.OutdatedClient, null, watcher)
                return
            }
            try {
                DB.get().restoreDatabase(ctx, snapshot)
            } catch (ex: DB.DBException) {
                L.w("_logIn - restoreDatabase", ex)
                notifyLoginWatchers(Error.DatabaseRestoreFailed, null, watcher)
                return
            }
        }

        val prefs = Prefs.get(ctx)
        prefs.symmetricKey = symmetricKey
        prefs.passwordSalt = authChallenge.user.passwordSalt
        val kp = KeyPair()
        kp.publicKey = authChallenge.user.publicKey
        kp.secretKey = secretKey
        prefs.keyPair = kp
        prefs.userId = userId
        prefs.username = username
        prefs.accessToken = accessToken

        notifyLoginWatchers(Error.None, null, watcher)

        // If the device has an FCM token, upload it
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            val exception = task.exception
            if (!task.isSuccessful && exception != null) {
                L.w("AuthenticationManager._login failed to obtain FCM registration token", exception)
            } else {
                OscarClient.queueAddFcmToken(ctx, accessToken, task.result)
            }
        }

        // request avatars from all friends
        val reqJson = UserComm.newAvatarRequest().toJSON()
        val friends = DB.get().getFriends()
        for (f in friends) {
            // A FriendRecord without its UserRecord is a programming error.
            val user = f.user!!
            val err = OscarClient.queueSendMessage(OscarClient.getQueue(ctx), user, kp, accessToken, reqJson, true, false)
            if (err != null) {
                L.w("Error queue avatar request to friend " + user.username + ": " + err)
            }
        }

        // schedule periodic location updates
        LocationWorker.scheduleLocationWorker(ctx)
        PassiveLocationReceiver.requestUpdates(ctx)
    }

    // ChallengeUnlock is the result of unlockChallenge. Its lateinit fields are set only when
    // error is Error.None.
    private class ChallengeUnlock(val error: Error, val errorDetail: String?) {
        lateinit var challenge: AuthenticationChallenge
        lateinit var passwordHash: ByteArray
        lateinit var secretKey: ByteArray
    }

    // unlockChallenge gets a login challenge from the server and unwraps the account's secret
    // key with the password. A wrong password fails with Error.IncorrectPassword.
    @WorkerThread
    private fun unlockChallenge(api: OscarAPI, username: String, password: String): ChallengeUnlock {
        val startChallengeResp = try {
            api.getAuthenticationChallenge(username).execute()
        } catch (ex: IOException) {
            return ChallengeUnlock(Error.AuthenticationChallengeCreationFailed, ex.localizedMessage)
        }
        if (!startChallengeResp.isSuccessful) {
            val err = OscarError.fromResponse(startChallengeResp)
            if (err != null && err.code == OscarError.ERROR_USER_NOT_FOUND) {
                return ChallengeUnlock(Error.UserNotFound, null)
            }
            return ChallengeUnlock(Error.Unknown, null)
        }
        val authChallenge = startChallengeResp.body()
        if (authChallenge == null) {
            return ChallengeUnlock(Error.MalformedAuthenticationChallengeResponse, null)
        }

        // The KDF parameters are used as the server returns them. Local defaults would fail for
        // accounts registered with other parameters.
        val hashCfg = HashConfig.create(
            authChallenge.user.passwordHashAlgorithm,
            authChallenge.user.passwordHashOperationsLimit,
            authChallenge.user.passwordHashMemoryLimit,
        )
        if (hashCfg == null) {
            return ChallengeUnlock(Error.UnknownPasswordHashAlgorithm, null)
        }
        // The password bytes are used without trimming or normalization, to match registration.
        val passwordHash = Sodium.stretchPassword(
            Sodium.getSymmetricKeyLength(),
            password.toByteArray(Constants.utf8),
            authChallenge.user.passwordSalt,
            hashCfg.alg.sodiumId,
            hashCfg.opsLimit,
            hashCfg.memLimit,
        )
        if (passwordHash == null) {
            return ChallengeUnlock(Error.NullPasswordHash, null)
        }

        // now try to decrypt the private key
        val secretKey = Sodium.symmetricKeyDecrypt(
            authChallenge.user.wrappedSecretKey,
            authChallenge.user.wrappedSecretKeyNonce,
            passwordHash,
        )
        if (secretKey == null) {
            return ChallengeUnlock(Error.IncorrectPassword, null)
        }

        val unlock = ChallengeUnlock(Error.None, null)
        unlock.challenge = authChallenge
        unlock.passwordHash = passwordHash
        unlock.secretKey = secretKey
        return unlock
    }

    /**
     * deleteAccount checks the password, sends a sharing revocation to each friend the account
     * shares with, and deletes the account from the server. It stops at the first step that
     * fails. After a successful deletion it logs out.
     */
    @AnyThread
    fun deleteAccount(ctx: Context, password: String, watcher: DeleteAccountWatcher) {
        App.runInBackground { performDeleteAccount(ctx, password, watcher) }
    }

    @WorkerThread
    private fun performDeleteAccount(ctx: Context, password: String, watcher: DeleteAccountWatcher) {
        val prefs = Prefs.get(ctx)
        val username = prefs.username
        val accessToken = prefs.accessToken
        val keyPair = prefs.keyPair
        if (username == null || accessToken == null || keyPair == null) {
            L.w("deleteAccount called while logged out")
            failDeleteAccount(watcher, DeleteAccountProblem.CheckingPasswordFailed)
            return
        }

        notifyDeleteAccountStep(watcher, DeleteAccountStep.CheckingPassword, 0, 0)
        val unlock = unlockChallenge(OscarClient.newInstance(null), username, password)
        if (unlock.error == Error.IncorrectPassword) {
            failDeleteAccount(watcher, DeleteAccountProblem.IncorrectPassword)
            return
        }
        if (unlock.error != Error.None) {
            L.w("deleteAccount: checking the password failed: " + unlock.error + " " + unlock.errorDetail)
            failDeleteAccount(watcher, DeleteAccountProblem.CheckingPasswordFailed)
            return
        }
        if (!unlock.secretKey.contentEquals(keyPair.secretKey)) {
            L.w("deleteAccount: the password unlocked a different secret key")
            failDeleteAccount(watcher, DeleteAccountProblem.CheckingPasswordFailed)
            return
        }

        val db = DB.get()
        val sharingWith = ArrayList<FriendRecord>()
        for (f in db.getFriends()) {
            if (f.sendingBoxId != null) {
                sharingWith.add(f)
            }
        }
        notifyDeleteAccountStep(watcher, DeleteAccountStep.TellingFriends, 0, sharingWith.size)
        for (i in 0 until sharingWith.size) {
            // A FriendRecord without its UserRecord is a programming error.
            val user = sharingWith[i].user!!
            val revocation = UserComm.newLocationSharingRevocation()
            val errMsg = OscarClient.immediatelySendMessage(user, accessToken, keyPair, revocation, false, false)
            if (errMsg != null) {
                L.w("deleteAccount: telling " + user.username + " failed: " + errMsg)
                failDeleteAccount(watcher, DeleteAccountProblem.TellingFriendsFailed)
                return
            }
            // The friend no longer reads the box. Stopping the sharing locally makes a retry skip
            // the friend.
            try {
                db.stopSharingWith(user)
            } catch (ex: DB.DBException) {
                L.w("deleteAccount: db.stopSharingWith", ex)
            }
            notifyDeleteAccountStep(watcher, DeleteAccountStep.TellingFriends, i + 1, sharingWith.size)
        }
        if (sharingWith.size > 0) {
            // The backup matters only if the deletion fails. After a successful deletion, the
            // backup worker returns early because the app is logged out.
            BackupDatabaseWorker.scheduleBackup(ctx)
        }

        notifyDeleteAccountStep(watcher, DeleteAccountStep.DeletingAccount, sharingWith.size, sharingWith.size)
        try {
            val response = OscarClient.newInstance(accessToken).deleteUser().execute()
            if (!response.isSuccessful) {
                L.w("deleteAccount: HTTP " + response.code() + " " + OscarError.fromResponse(response))
                failDeleteAccount(watcher, DeleteAccountProblem.DeletingAccountFailed)
                return
            }
        } catch (ex: IOException) {
            L.w("deleteAccount: deleteUser", ex)
            failDeleteAccount(watcher, DeleteAccountProblem.DeletingAccountFailed)
            return
        }

        // The server deleted the account's push tokens, so logOut has no token to delete.
        prefs.fcmToken = null
        logOut(ctx, null)
    }

    @WorkerThread
    private fun notifyDeleteAccountStep(watcher: DeleteAccountWatcher, step: DeleteAccountStep, friendsDone: Int, friendsTotal: Int) {
        App.runOnUiThread { watcher.onDeleteAccountStep(step, friendsDone, friendsTotal) }
    }

    @WorkerThread
    private fun failDeleteAccount(watcher: DeleteAccountWatcher, problem: DeleteAccountProblem) {
        App.runOnUiThread { watcher.onDeleteAccountFailed(problem) }
    }

    @AnyThread
    fun logOut(ctx: Context, completion: LogoutWatcher?) {
        App.runInBackground {
            val prefs = Prefs.get(ctx)
            val accessToken = prefs.accessToken
            val fcmToken = prefs.fcmToken
            if (accessToken != null && fcmToken != null) {
                OscarClient.queueDeleteFcmToken(ctx, accessToken, fcmToken)
            }
            prefs.clearAll()
            DB.get().deleteAllData()
            LocationWorker.unscheduleLocationWorker(ctx)
            PassiveLocationReceiver.stopUpdates(ctx)
            AvatarManager.deleteAll(ctx)
            App.runOnUiThread {
                if (completion != null) {
                    completion.onUserLoggedOut()
                }
                for (ref in listeners) {
                    val l = ref.get()
                    if (l != null) {
                        l.onUserLoggedOut()
                    }
                }
            }
        }
    }

    //region Listener management

    fun addListener(listener: Listener) {
        listeners.add(WeakReference(listener))
    }

    @WorkerThread
    private fun notifyLoginWatchers(err: Error, detail: String?, watcher: LoginWatcher?) {
        App.runOnUiThread {
            if (watcher != null) {
                watcher.onUserLoggedIn(err, detail)
            }
            for (ref in listeners) {
                val l = ref.get()
                if (l != null) {
                    l.onUserLoggedIn(err, detail)
                }
            }
        }
    }

    fun removeListener(listener: Listener) {
        var i = 0
        while (i < listeners.size) {
            val l = listeners[i].get()
            if (l == null || l === listener) {
                listeners.removeAt(i)
                continue
            }
            i++
        }
    }

    interface Listener : LoginWatcher, LogoutWatcher {
        @UiThread
        override fun onUserLoggedIn(err: Error, detail: String?) {
        }

        @UiThread
        override fun onUserLoggedOut() {
        }
    }

    fun interface LoginWatcher {
        @UiThread
        fun onUserLoggedIn(err: Error, detail: String?)
    }

    fun interface LogoutWatcher {
        @UiThread
        fun onUserLoggedOut()
    }

    enum class DeleteAccountStep {
        CheckingPassword,
        TellingFriends,
        DeletingAccount,
    }

    // DeleteAccountProblem is the reason deleteAccount stopped. Each value except
    // IncorrectPassword names the step that failed.
    enum class DeleteAccountProblem {
        IncorrectPassword,
        CheckingPasswordFailed,
        TellingFriendsFailed,
        DeletingAccountFailed,
    }

    // DeleteAccountWatcher receives the progress of deleteAccount. A successful deletion ends
    // with onUserLoggedOut to the Listeners instead of a call to the watcher.
    interface DeleteAccountWatcher {
        /**
         * onDeleteAccountStep reports the step that started. friendsDone and friendsTotal count
         * the revocations sent and the friends the account shares with. Both are 0 before the
         * TellingFriends step.
         */
        @UiThread
        fun onDeleteAccountStep(step: DeleteAccountStep, friendsDone: Int, friendsTotal: Int)

        @UiThread
        fun onDeleteAccountFailed(problem: DeleteAccountProblem)
    }

    //endregion

    companion object {
        @Volatile
        private var singleton: AuthenticationManager? = null

        fun get(): AuthenticationManager {
            synchronized(AuthenticationManager::class.java) {
                var s = singleton
                if (s == null) {
                    s = AuthenticationManager()
                    singleton = s
                }
                return s
            }
        }

        @AnyThread
        @CheckResult
        fun isLoggedIn(ctx: Context): Boolean {
            val prefs = Prefs.get(ctx)
            val token = prefs.accessToken
            val keyPair = prefs.keyPair
            val passwordSalt = prefs.passwordSalt
            val symmetricKey = prefs.symmetricKey
            val userId = prefs.userId
            return token != null && keyPair != null && passwordSalt != null && symmetricKey != null && userId != null
        }
    }
}
