package app.lifelog.security

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFails
import kotlin.test.assertNotEquals

class EncryptedRecordCodecTest {
    private val codec = EncryptedRecordCodec()

    @Test
    fun roundTripsPayloadAndBindsRecordIdentity() {
        val vault = VaultManager().create("correct horse battery staple".toCharArray())
        val payload = "private diary body".encodeToByteArray()
        val encrypted = codec.encrypt(vault.session.masterKey, "diary_entry", "entry-42", 1, payload)
        assertContentEquals(payload, codec.decrypt(vault.session.masterKey, "diary_entry", "entry-42", 1, encrypted))
        assertFails { codec.decrypt(vault.session.masterKey, "diary_entry", "entry-43", 1, encrypted) }
        assertFails { codec.decrypt(vault.session.masterKey, "feature_record", "entry-42", 1, encrypted) }
        assertFails { codec.decrypt(vault.session.masterKey, "diary_entry", "entry-42", 2, encrypted) }
        vault.session.destroy()
    }

    @Test
    fun usesFreshNonceForEveryWrite() {
        val vault = VaultManager().create("correct horse battery staple".toCharArray())
        val payload = "same payload".encodeToByteArray()
        val first = codec.encrypt(vault.session.masterKey, "diary_entry", "entry-1", 1, payload)
        val second = codec.encrypt(vault.session.masterKey, "diary_entry", "entry-1", 1, payload)
        assertNotEquals(first.toList(), second.toList())
        vault.session.destroy()
    }

    @Test
    fun rejectsTamperingAndMalformedEnvelopes() {
        val vault = VaultManager().create("correct horse battery staple".toCharArray())
        val encrypted = codec.encrypt(vault.session.masterKey, "diary_entry", "entry-1", 1, byteArrayOf(1, 2, 3))
        val altered = encrypted.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        assertFails { codec.decrypt(vault.session.masterKey, "diary_entry", "entry-1", 1, altered) }
        assertFails { codec.decrypt(vault.session.masterKey, "diary_entry", "entry-1", 1, byteArrayOf(1, 2)) }
        vault.session.destroy()
    }
}
