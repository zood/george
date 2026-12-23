package xyz.zood.george.network
import android.content.Context
import android.net.ConnectivityManager
import xyz.zood.george.L

object Network {
    /**
     * Determine whether background data usage is restricted for this app.
     * @param context A Context object
     * @return true if background data is restricted. false, otherwise.
     */
    fun isBackgroundDataRestricted(context: Context): Boolean {
        val connMgr = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager?
        if (connMgr == null) {
            L.w("ConnectivityManager was null!")
            return false
        }

        return connMgr.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
    }
}
