package app.lifelog.sync

import app.lifelog.domain.DiaryEntry
import app.lifelog.security.AndroidAttachmentBackupItem
import kotlinx.datetime.Clock
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals
import kotlin.test.assertContentEquals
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


    @Test
    fun versionTwoArchiveRoundTripsAttachmentPayloadAndVersionOneRemainsReadable() {
        val now = Clock.System.now()
        val payload = "encrypted attachment source bytes".encodeToByteArray()
        val snapshot = SyncArchiveSnapshot(
            exportedAt = now,
            entries = listOf(DiaryEntry(id = "entry-with-file", title = "Photo", body = "", createdAt = now)),
            featureRecords = emptyList(),
            attachments = listOf(
                AndroidAttachmentBackupItem(
                    id = "attachment-1",
                    diaryEntryId = "entry-with-file",
                    displayName = "memory.jpg",
                    mimeType = "image/jpeg",
                    createdAtEpochMillis = 123456L,
                    bytes = payload
                )
            )
        )
        val encoded = SyncArchiveCodec.encode(snapshot)
        try {
            val decoded = SyncArchiveCodec.decode(encoded)
            assertEquals(2, decoded.attachments.size.coerceAtMost(1) + 1) // v2 carries attachment section
            assertEquals("attachment-1", decoded.attachments.single().id)
            assertEquals("memory.jpg", decoded.attachments.single().displayName)
            assertContentEquals(payload, decoded.attachments.single().bytes)
            decoded.attachments.forEach { it.bytes.fill(0) }

            // A v1 archive ended immediately after the feature records. Remove v2's
            // zero/non-zero attachment section only for a fixture with no attachments.
            val legacyBase = SyncArchiveCodec.encode(snapshot.copy(attachments = emptyList()))
            legacyBase[8] = 0
            legacyBase[9] = 0
            legacyBase[10] = 0
            legacyBase[11] = 1
            val legacy = legacyBase.copyOf(legacyBase.size - 4)
            try {
                val restored = SyncArchiveCodec.decode(legacy)
                assertTrue(restored.attachments.isEmpty())
                assertEquals("entry-with-file", restored.entries.single().id)
            } finally {
                legacyBase.fill(0)
                legacy.fill(0)
            }
        } finally {
            payload.fill(0)
            encoded.fill(0)
        }
    }

    @Test
    fun encoderRejectsAttachmentsThatReferenceMissingEntriesAndDuplicateIds() {
        val now = Clock.System.now()
        val missingParent = SyncArchiveSnapshot(
            exportedAt = now,
            entries = emptyList(),
            featureRecords = emptyList(),
            attachments = listOf(AndroidAttachmentBackupItem(
                "file-1", "missing-entry", "file.bin", "application/octet-stream",
                1L, byteArrayOf(1)
            ))
        )
        assertFailsWith<IllegalArgumentException> { SyncArchiveCodec.encode(missingParent) }

        val duplicateIds = SyncArchiveSnapshot(
            exportedAt = now,
            entries = listOf(DiaryEntry(id = "entry-1", title = "Diary", body = "", createdAt = now)),
            featureRecords = emptyList(),
            attachments = listOf(
                AndroidAttachmentBackupItem("same", "entry-1", "a.bin", "application/octet-stream", 1L, byteArrayOf(1)),
                AndroidAttachmentBackupItem("same", "entry-1", "b.bin", "application/octet-stream", 2L, byteArrayOf(2))
            )
        )
        assertFailsWith<IllegalArgumentException> { SyncArchiveCodec.encode(duplicateIds) }
        missingParent.attachments.forEach { it.bytes.fill(0) }
        duplicateIds.attachments.forEach { it.bytes.fill(0) }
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
