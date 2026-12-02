package app.lifelog.sync

import app.lifelog.domain.DiaryEntry
import kotlinx.datetime.Clock
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AndroidSyncArchiveCodecTest {
    @Test
    fun encoderRejectsDuplicateDiaryRecordIds() {
        val now = Clock.System.now()
        val snapshot = SyncArchiveSnapshot(
            exportedAt = now,
            entries = listOf(
                DiaryEntry(id = "same-id", title = "First", body = "One", createdAt = now),
                DiaryEntry(id = "same-id", title = "Second", body = "Two", createdAt = now)
            ),
            featureRecords = emptyList()
        )

        assertFailsWith<IllegalArgumentException> {
            SyncArchiveCodec.encode(snapshot)
        }
    }

    @Test
    fun decoderRejectsDuplicateDiaryRecordIdsInCraftedArchive() {
        val now = Clock.System.now()
        val snapshot = SyncArchiveSnapshot(
            exportedAt = now,
            entries = listOf(
                DiaryEntry(id = "a1", title = "First", body = "One", createdAt = now),
                DiaryEntry(id = "b2", title = "Second", body = "Two", createdAt = now)
            ),
            featureRecords = emptyList()
        )
        val archive = SyncArchiveCodec.encode(snapshot)
        val encodedId = byteArrayOf(0, 0, 0, 2, 'b'.code.toByte(), '2'.code.toByte())
        val secondIdOffset = archive.indexOfSequence(encodedId)
        assertTrue(secondIdOffset >= 0, "Could not locate the second record ID in test archive.")

        // Replace b2 with a1 without changing the archive's length or field framing.
        archive[secondIdOffset + 4] = 'a'.code.toByte()
        archive[secondIdOffset + 5] = '1'.code.toByte()
        try {
            assertFailsWith<IllegalArgumentException> {
                SyncArchiveCodec.decode(archive)
            }
        } finally {
            archive.fill(0)
        }
    }

    private fun ByteArray.indexOfSequence(sequence: ByteArray): Int {
        if (sequence.isEmpty() || sequence.size > size) return -1
        for (start in 0..(size - sequence.size)) {
            var matches = true
            for (offset in sequence.indices) {
                if (this[start + offset] != sequence[offset]) {
                    matches = false
                    break
                }
            }
            if (matches) return start
        }
        return -1
    }
}
