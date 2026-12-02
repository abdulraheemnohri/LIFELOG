package app.lifelog.sync

import android.content.Context
import android.util.Base64
import java.security.MessageDigest

/**
 * Persistent local replay guard for short-lived pairing invites.
 *
 * Only a SHA-256 digest of the 128-bit invite token is persisted. A token is
 * consumed atomically before the caller proceeds with peer authentication.
 * This guard is device-local; a future receiver must also enforce a handshake
 * timeout and bind the consumed invite to the active pairing attempt.
 */
class AndroidPairingInviteReplayGuard(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Returns true exactly once for a valid, currently-live invite on this install.
     * Invalid, expired, excessively long-lived, or previously consumed invites return false.
     */
    fun consume(invite: PairingInvite, nowEpochMillis: Long): Boolean = synchronized(processLock) {
        if (!PairingInviteCodec.isValidToken(invite.token)) return@synchronized false
        if (invite.expiresAtEpochMillis <= nowEpochMillis) return@synchronized false
        if (invite.expiresAtEpochMillis - nowEpochMillis > MAX_INVITE_LIFETIME_MS) return@synchronized false

        val digest = MessageDigest.getInstance("SHA-256").digest(
            invite.token.toByteArray(Charsets.US_ASCII)
        )
        val key = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        digest.fill(0)

        val entries = prefs.getStringSet(KEY_CONSUMED, emptySet())
            .orEmpty()
            .mapNotNull { encoded ->
                val separator = encoded.lastIndexOf('|')
                if (separator <= 0) null
                else {
                    val hash = encoded.substring(0, separator)
                    val expiry = encoded.substring(separator + 1).toLongOrNull() ?: return@mapNotNull null
                    if (expiry <= nowEpochMillis) null else hash to expiry
                }
            }
        if (entries.any { it.first == key }) return@synchronized false

        val updated = (entries + (key to invite.expiresAtEpochMillis))
            .sortedByDescending { it.second }
            .take(MAX_RETAINED_INVITES)
            .map { (hash, expiry) -> "$hash|$expiry" }
            .toSet()
        prefs.edit().putStringSet(KEY_CONSUMED, updated).commit()
    }

    companion object {
        private const val PREFS = "lifelog_pairing_invite_replay"
        private const val KEY_CONSUMED = "consumed_invites_v1"
        private const val MAX_RETAINED_INVITES = 128
        private const val MAX_INVITE_LIFETIME_MS = 5 * 60 * 1000L
        private val processLock = Any()
    }
}
