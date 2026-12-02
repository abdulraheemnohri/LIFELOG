package app.lifelog.sync

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

class SyncFrameCodecTest {
    @Test
    fun roundTripsOpaquePayload() {
        val payload = byteArrayOf(0, 1, 2, -1, 42)
        assertContentEquals(payload, SyncFrameCodec.decode(SyncFrameCodec.encode(payload)))
    }

    @Test
    fun rejectsEmptyPayload() {
        assertFailsWith<IllegalArgumentException> { SyncFrameCodec.encode(byteArrayOf()) }
    }

    @Test
    fun rejectsTruncatedHeaderAndPayload() {
        assertFailsWith<IllegalArgumentException> { SyncFrameCodec.decode(byteArrayOf(0x4c, 0x53)) }
        val valid = SyncFrameCodec.encode(byteArrayOf(7, 8, 9))
        assertFailsWith<IllegalArgumentException> { SyncFrameCodec.decode(valid.copyOf(valid.size - 1)) }
    }

    @Test
    fun rejectsWrongMagicAndTrailingBytes() {
        val valid = SyncFrameCodec.encode(byteArrayOf(7, 8, 9))
        val wrongMagic = valid.copyOf().also { it[0] = 0 }
        assertFailsWith<IllegalArgumentException> { SyncFrameCodec.decode(wrongMagic) }
        assertFailsWith<IllegalArgumentException> {
            SyncFrameCodec.decode(valid + byteArrayOf(10))
        }
    }

    @Test
    fun rejectsZeroAndOversizedDeclaredLengths() {
        val zero = SyncFrameCodec.encode(byteArrayOf(1)).also {
            it[6] = 0; it[7] = 0; it[8] = 0; it[9] = 0
        }
        assertFailsWith<IllegalArgumentException> { SyncFrameCodec.decode(zero) }
        val oversized = byteArrayOf(0x4c, 0x53, 0x59, 0x4e, 0x43, 0x31, 0x08, 0x00, 0x00, 0x01)
        assertFailsWith<IllegalArgumentException> { SyncFrameCodec.decode(oversized) }
    }
}
