package app.lifelog.sync

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

class AndroidSecureSyncRecordCodecTest {
    private val sessionKey = ByteArray(32) { (it + 1).toByte() }
    private val transcript = ByteArray(32) { (it * 3 + 7).toByte() }

    @Test
    fun initiatorAndResponderExchangeAuthenticatedRecords() {
        val initiator = AndroidSecureSyncRecordCodec(sessionKey, transcript, true)
        val responder = AndroidSecureSyncRecordCodec(sessionKey, transcript, false)
        try {
            val outbound = "private diary record".encodeToByteArray()
            val sealed = initiator.seal(outbound)
            assertContentEquals(outbound, responder.open(sealed))

            val reply = "received and verified".encodeToByteArray()
            val sealedReply = responder.seal(reply)
            assertContentEquals(reply, initiator.open(sealedReply))
        } finally {
            initiator.close()
            responder.close()
        }
    }

    @Test
    fun rejectsReplayAndOutOfOrderRecords() {
        val sender = AndroidSecureSyncRecordCodec(sessionKey, transcript, true)
        val receiver = AndroidSecureSyncRecordCodec(sessionKey, transcript, false)
        try {
            val first = sender.seal(byteArrayOf(1))
            val second = sender.seal(byteArrayOf(2))
            assertFails { receiver.open(second) }
            assertContentEquals(byteArrayOf(1), receiver.open(first))
            assertFails { receiver.open(first) }
        } finally {
            sender.close()
            receiver.close()
        }
    }

    @Test
    fun rejectsTamperingAndDifferentHandshakeTranscript() {
        val sender = AndroidSecureSyncRecordCodec(sessionKey, transcript, true)
        val receiver = AndroidSecureSyncRecordCodec(sessionKey, transcript, false)
        val otherSession = AndroidSecureSyncRecordCodec(
            sessionKey,
            ByteArray(32) { (it + 9).toByte() },
            false
        )
        try {
            val record = sender.seal("authenticated".encodeToByteArray())
            val tampered = record.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
            assertFails { receiver.open(tampered) }
            assertFails { otherSession.open(record) }
        } finally {
            sender.close()
            receiver.close()
            otherSession.close()
        }
    }

    @Test
    fun refusesUseAfterClose() {
        val codec = AndroidSecureSyncRecordCodec(sessionKey, transcript, true)
        codec.close()
        assertFails { codec.seal(byteArrayOf(1)) }
        assertTrue(runCatching { codec.close() }.isSuccess)
    }
}
