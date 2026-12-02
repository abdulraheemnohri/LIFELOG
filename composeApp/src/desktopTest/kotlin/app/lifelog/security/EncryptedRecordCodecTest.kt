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
        try {
            val payload = "private diary body".encodeToByteArray()
            vault.session.useKey { key ->
                val encrypted = codec.encrypt(key, "diary_entry", "entry-42", 1, payload)
                assertContentEquals(payload, codec.decrypt(key, "diary_entry", "entry-42", 1, encrypted))
                assertFails { codec.decrypt(key, "diary_entry", "entry-43", 1, encrypted) }
                assertFails { codec.decrypt(key, "feature_record", "entry-42", 1, encrypted) }
                assertFails { codec.decrypt(key, "diary_entry", "entry-42", 2, encrypted) }
            }
        } finally {
            vault.session.destroy()
        }
    }

    @Test
    fun usesFreshNonceForEveryWrite() {
        val vault = VaultManager().create("correct horse battery staple".toCharArray())
        try {
            val payload = "same payload".encodeToByteArray()
            vault.session.useKey { key ->
                val first = codec.encrypt(key, "diary_entry", "entry-1", 1, payload)
                val second = codec.encrypt(key, "diary_entry", "entry-1", 1, payload)
                assertNotEquals(first.toList(), second.toList())
            }
        } finally {
            vault.session.destroy()
        }
    }

    @Test
    fun rejectsTamperingAndMalformedEnvelopes() {
        val vault = VaultManager().create("correct horse battery staple".toCharArray())
        try {
            vault.session.useKey { key ->
                val encrypted = codec.encrypt(key, "diary_entry", "entry-1", 1, byteArrayOf(1, 2, 3))
                val altered = encrypted.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
                assertFails { codec.decrypt(key, "diary_entry", "entry-1", 1, altered) }
                assertFails { codec.decrypt(key, "diary_entry", "entry-1", 1, byteArrayOf(1, 2)) }
            }
        } finally {
            vault.session.destroy()
        }
    }
}
