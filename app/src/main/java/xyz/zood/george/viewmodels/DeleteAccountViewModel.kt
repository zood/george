package xyz.zood.george.viewmodels

import android.content.Context
import androidx.annotation.UiThread
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import xyz.zood.george.AuthenticationManager
import xyz.zood.george.AuthenticationManager.DeleteAccountProblem
import xyz.zood.george.AuthenticationManager.DeleteAccountStep

// DeleteAccountViewModel holds the delete account screen's state. Scoped to the screen's back
// stack entry, it keeps a deletion in progress across the screen being recreated.
class DeleteAccountViewModel : ViewModel(), AuthenticationManager.DeleteAccountWatcher {
    val password = mutableStateOf("")
    // running is true from the tap on the delete button until the deletion fails.
    val running = mutableStateOf(false)
    val step = mutableStateOf(DeleteAccountStep.CheckingPassword)
    val friendsDone = mutableIntStateOf(0)
    val friendsTotal = mutableIntStateOf(0)
    // problem is the reason the last attempt stopped, or null.
    val problem = mutableStateOf<DeleteAccountProblem?>(null)

    @UiThread
    fun delete(ctx: Context) {
        if (running.value || password.value.isEmpty()) {
            return
        }
        running.value = true
        problem.value = null
        step.value = DeleteAccountStep.CheckingPassword
        friendsDone.intValue = 0
        friendsTotal.intValue = 0
        AuthenticationManager.get().deleteAccount(ctx.applicationContext, password.value, this)
    }

    // onPasswordChange stores the new password and clears an incorrect password error.
    @UiThread
    fun onPasswordChange(newPassword: String) {
        password.value = newPassword
        if (problem.value == DeleteAccountProblem.IncorrectPassword) {
            problem.value = null
        }
    }

    override fun onDeleteAccountStep(step: DeleteAccountStep, friendsDone: Int, friendsTotal: Int) {
        this.step.value = step
        this.friendsDone.intValue = friendsDone
        this.friendsTotal.intValue = friendsTotal
    }

    override fun onDeleteAccountFailed(problem: DeleteAccountProblem) {
        running.value = false
        this.problem.value = problem
    }
}
