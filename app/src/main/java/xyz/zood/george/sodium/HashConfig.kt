package xyz.zood.george.sodium
import androidx.annotation.AnyThread

// HashConfig holds the password KDF parameters. The server stores them per account and returns
// them at login, so every value is part of the protocol, pinned by HashConfigTest.
class HashConfig(
    val alg: Algorithm,
    val opsLimit: Long,
    val memLimit: Long,
) {

    enum class MemSecurity {
        Interactive,
        Moderate,
        Sensitive,
        Custom,
    }

    enum class OpsSecurity {
        Interactive,
        Moderate,
        Sensitive,
        ZoodSensitive,
        Custom,
    }

    /**
     * Algorithm is a password hashing algorithm. Its protocolName, such as "argon2id13", is the
     * identifier the server stores and returns. The enum's own name, such as "Argon2id13", must
     * never be sent to the server.
     */
    enum class Algorithm(
        val protocolName: String,
        val sodiumId: Int,
        val saltLength: Int,
    ) {
        Argon2i13("argon2i13", 1, 16),
        Argon2id13("argon2id13", 2, 16);

        companion object {
            @AnyThread
            fun get(protocolName: String?): Algorithm? {
                for (a in entries) {
                    if (a.protocolName == protocolName) {
                        return a
                    }
                }
                return null
            }
        }
    }

    constructor(alg: Algorithm, opsSecurity: OpsSecurity, memSecurity: MemSecurity) :
            this(alg, opsLimitFor(alg, opsSecurity), memLimitFor(alg, memSecurity))

    @get:AnyThread
    val memSecurity: MemSecurity
        get() = when (alg) {
            Algorithm.Argon2i13 -> when (memLimit) {
                ARGON2I13_MEMLIMIT_INTERACTIVE -> MemSecurity.Interactive
                ARGON2I13_MEMLIMIT_MODERATE -> MemSecurity.Moderate
                ARGON2I13_MEMLIMIT_SENSITIVE -> MemSecurity.Sensitive
                else -> MemSecurity.Custom
            }
            Algorithm.Argon2id13 -> when (memLimit) {
                ARGON2ID13_MEMLIMIT_INTERACTIVE -> MemSecurity.Interactive
                ARGON2ID13_MEMLIMIT_MODERATE -> MemSecurity.Moderate
                ARGON2ID13_MEMLIMIT_SENSITIVE -> MemSecurity.Sensitive
                else -> MemSecurity.Custom
            }
        }

    @get:AnyThread
    val opsSecurity: OpsSecurity
        get() = when (alg) {
            Algorithm.Argon2i13 -> when (opsLimit) {
                ARGON2I13_OPSLIMIT_INTERACTIVE -> OpsSecurity.Interactive
                ARGON2I13_OPSLIMIT_MODERATE -> OpsSecurity.Moderate
                ARGON2I13_OPSLIMIT_SENSITIVE -> OpsSecurity.Sensitive
                ARGON2I13_OPSLIMIT_ZOODSENSITIVE -> OpsSecurity.ZoodSensitive
                else -> OpsSecurity.Custom
            }
            Algorithm.Argon2id13 -> when (opsLimit) {
                ARGON2ID13_OPSLIMIT_INTERACTIVE -> OpsSecurity.Interactive
                ARGON2ID13_OPSLIMIT_MODERATE -> OpsSecurity.Moderate
                ARGON2ID13_OPSLIMIT_SENSITIVE -> OpsSecurity.Sensitive
                ARGON2ID13_OPSLIMIT_ZOODSENSITIVE -> OpsSecurity.ZoodSensitive
                else -> OpsSecurity.Custom
            }
        }

    override fun toString(): String = "HashConfig{alg=$alg, opsLimit=$opsLimit, memLimit=$memLimit}"

    companion object {
        // These values were all pulled from libsodium
        private const val ARGON2I13_OPSLIMIT_INTERACTIVE = 4L
        private const val ARGON2I13_OPSLIMIT_MODERATE = 6L
        private const val ARGON2I13_OPSLIMIT_SENSITIVE = 8L
        private const val ARGON2I13_OPSLIMIT_ZOODSENSITIVE = 40L
        private const val ARGON2I13_MEMLIMIT_INTERACTIVE = 33554432L    // 32 MB
        private const val ARGON2I13_MEMLIMIT_MODERATE = 134217728L      // 128 MB
        private const val ARGON2I13_MEMLIMIT_SENSITIVE = 536870912L     // 512 MB

        private const val ARGON2ID13_OPSLIMIT_INTERACTIVE = 2L
        private const val ARGON2ID13_OPSLIMIT_MODERATE = 3L
        private const val ARGON2ID13_OPSLIMIT_SENSITIVE = 4L
        private const val ARGON2ID13_OPSLIMIT_ZOODSENSITIVE = 30L
        private const val ARGON2ID13_MEMLIMIT_INTERACTIVE = 67108864L   // 64 MB
        private const val ARGON2ID13_MEMLIMIT_MODERATE = 268435456L     // 256 MB
        private const val ARGON2ID13_MEMLIMIT_SENSITIVE = 1073741824L   // 1024 MB

        private const val CUSTOM_NOT_ALLOWED =
            "'Custom' is not a valid option. Must use one of 'interactive', 'moderate' or 'sensitive'"

        fun create(algName: String, opsLimit: Long, memLimit: Long): HashConfig? {
            val alg = Algorithm.get(algName)
            if (alg == null) {
                return null
            }
            return HashConfig(alg, opsLimit, memLimit)
        }

        private fun opsLimitFor(alg: Algorithm, sec: OpsSecurity): Long = when (alg) {
            Algorithm.Argon2i13 -> when (sec) {
                OpsSecurity.Interactive -> ARGON2I13_OPSLIMIT_INTERACTIVE
                OpsSecurity.Moderate -> ARGON2I13_OPSLIMIT_MODERATE
                OpsSecurity.Sensitive -> ARGON2I13_OPSLIMIT_SENSITIVE
                OpsSecurity.ZoodSensitive -> ARGON2I13_OPSLIMIT_ZOODSENSITIVE
                OpsSecurity.Custom -> throw RuntimeException(CUSTOM_NOT_ALLOWED)
            }
            Algorithm.Argon2id13 -> when (sec) {
                OpsSecurity.Interactive -> ARGON2ID13_OPSLIMIT_INTERACTIVE
                OpsSecurity.Moderate -> ARGON2ID13_OPSLIMIT_MODERATE
                OpsSecurity.Sensitive -> ARGON2ID13_OPSLIMIT_SENSITIVE
                OpsSecurity.ZoodSensitive -> ARGON2ID13_OPSLIMIT_ZOODSENSITIVE
                OpsSecurity.Custom -> throw RuntimeException(CUSTOM_NOT_ALLOWED)
            }
        }

        private fun memLimitFor(alg: Algorithm, sec: MemSecurity): Long = when (alg) {
            Algorithm.Argon2i13 -> when (sec) {
                MemSecurity.Interactive -> ARGON2I13_MEMLIMIT_INTERACTIVE
                MemSecurity.Moderate -> ARGON2I13_MEMLIMIT_MODERATE
                MemSecurity.Sensitive -> ARGON2I13_MEMLIMIT_SENSITIVE
                MemSecurity.Custom -> throw RuntimeException(CUSTOM_NOT_ALLOWED)
            }
            Algorithm.Argon2id13 -> when (sec) {
                MemSecurity.Interactive -> ARGON2ID13_MEMLIMIT_INTERACTIVE
                MemSecurity.Moderate -> ARGON2ID13_MEMLIMIT_MODERATE
                MemSecurity.Sensitive -> ARGON2ID13_MEMLIMIT_SENSITIVE
                MemSecurity.Custom -> throw RuntimeException(CUSTOM_NOT_ALLOWED)
            }
        }
    }
}
