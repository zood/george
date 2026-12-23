package xyz.zood.george
object Config {
    fun apiAddress(): String = "api.zood.xyz"

    private fun apiSecure(): Boolean = true

    fun httpScheme(): String = if (apiSecure()) "https" else "http"

    fun wsScheme(): String = if (apiSecure()) "wss" else "ws"
}
