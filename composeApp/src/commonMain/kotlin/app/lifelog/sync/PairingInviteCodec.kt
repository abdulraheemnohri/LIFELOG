package app.lifelog.sync

/**
 * Versioned, short-lived QR/manual invitation envelope.
 *
 * The token is a high-entropy one-time secret, not a device identity or a paired-device record.
 * Parsing an invite never marks a peer trusted; both devices must still approve a connection.
 */
data class PairingInvite(
    val expiresAtEpochMillis: Long,
    val token: String
)

object PairingInviteCodec {
    private const val PREFIX = "LIFELOG-PAIR:1:"
    const val TOKEN_LENGTH = 22

    fun encode(invite: PairingInvite): String {
        require(invite.expiresAtEpochMillis > 0L) { "Invalid invitation expiry." }
        require(isValidToken(invite.token)) { "Invalid invitation token." }
        return "$PREFIX${invite.expiresAtEpochMillis}:${invite.token}"
    }

    fun parse(payload: String?, nowEpochMillis: Long): PairingInvite? {
        if (payload == null || !payload.startsWith(PREFIX)) return null
        val fields = payload.removePrefix(PREFIX).split(':')
        if (fields.size != 2) return null
        val expiry = fields[0].toLongOrNull() ?: return null
        val token = fields[1]
        if (expiry <= nowEpochMillis || !isValidToken(token)) return null
        // Invites are intentionally short lived; reject malformed or unexpectedly long leases.
        if (expiry - nowEpochMillis > MAX_REMAINING_LIFETIME_MS) return null
        return PairingInvite(expiry, token)
    }

    fun isValidToken(token: String): Boolean =
        token.length == TOKEN_LENGTH && token.all {
            it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_'
        }

    private const val MAX_REMAINING_LIFETIME_MS = 5 * 60 * 1000L
}
