package app.lifelog.sync

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PairingHelloWireCodecTest {
    private fun sample() = PairingHelloWire(
        role = 0,
        deviceId = "device_12345678",
        identityPublicKey = byteArrayOf(1, 2, 3),
        ephemeralPublicKey = byteArrayOf(4, 5, 6),
        nonce = ByteArray(32) { it.toByte() },
        tokenProof = ByteArray(32) { (it + 1).toByte() },
        identitySignature = ByteArray(64) { (it + 2).toByte() }
    )

    @Test
    fun roundTripsAllFields() {
        val value = sample()
        val decoded = PairingHelloWireCodec.decode(PairingHelloWireCodec.encode(value))
        assertEquals(value.role, decoded.role)
        assertEquals(value.deviceId, decoded.deviceId)
        assertContentEquals(value.identityPublicKey, decoded.identityPublicKey)
        assertContentEquals(value.ephemeralPublicKey, decoded.ephemeralPublicKey)
        assertContentEquals(value.nonce, decoded.nonce)
        assertContentEquals(value.tokenProof, decoded.tokenProof)
        assertContentEquals(value.identitySignature, decoded.identitySignature)
    }

    @Test
    fun rejectsInvalidRoleAndFieldLengths() {
        assertFailsWith<IllegalArgumentException> {
            PairingHelloWireCodec.encode(sample().copy(role = 2))
        }
        assertFailsWith<IllegalArgumentException> {
            PairingHelloWireCodec.encode(sample().copy(nonce = byteArrayOf(1)))
        }
    }

    @Test
    fun rejectsBadMagicTruncationAndTrailingData() {
        val encoded = PairingHelloWireCodec.encode(sample())
        assertFailsWith<IllegalArgumentException> {
            PairingHelloWireCodec.decode(encoded.copyOf().also { it[0] = 0 })
        }
        assertFailsWith<IllegalArgumentException> {
            PairingHelloWireCodec.decode(encoded.copyOf(encoded.size - 1))
        }
        assertFailsWith<IllegalArgumentException> {
            PairingHelloWireCodec.decode(encoded + byteArrayOf(0))
        }
    }

    @Test
    fun rejectsOversizedMessage() {
        assertFailsWith<IllegalArgumentException> {
            PairingHelloWireCodec.decode(ByteArray(PairingHelloWireCodec.MAX_MESSAGE_BYTES + 1))
        }
    }
}
