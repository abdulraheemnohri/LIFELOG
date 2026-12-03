package app.lifelog.sync

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AndroidAttachmentSyncSelectionTest {
    @Test
    fun selectsOnlyEnabledMimeCategories() {
        val settings = mapOf(
            "sync.content.photos" to "true",
            "sync.content.videos" to "false",
            "sync.content.voice" to "true",
            "sync.content.attachments" to "false"
        )

        assertTrue(isAttachmentSelectedForSync("image/jpeg", true, settings))
        assertTrue(isAttachmentSelectedForSync("IMAGE/PNG", true, settings))
        assertFalse(isAttachmentSelectedForSync("video/mp4", true, settings))
        assertTrue(isAttachmentSelectedForSync("audio/ogg", true, settings))
        assertFalse(isAttachmentSelectedForSync("application/pdf", true, settings))
    }

    @Test
    fun genericFilesUseOtherAttachmentsSetting() {
        val settings = mapOf("sync.content.attachments" to "true")
        assertTrue(isAttachmentSelectedForSync("application/pdf", true, settings))
        assertTrue(isAttachmentSelectedForSync("application/zip", true, settings))
        assertFalse(isAttachmentSelectedForSync("image/jpeg", true, settings))
        assertFalse(isAttachmentSelectedForSync("video/mp4", true, settings))
        assertFalse(isAttachmentSelectedForSync("audio/mpeg", true, settings))
    }

    @Test
    fun attachmentIsNeverSelectedWithoutItsParentDiaryEntry() {
        val settings = mapOf(
            "sync.content.photos" to "true",
            "sync.content.videos" to "true",
            "sync.content.voice" to "true",
            "sync.content.attachments" to "true"
        )
        listOf("image/jpeg", "video/mp4", "audio/mpeg", "application/pdf").forEach { mime ->
            assertFalse(isAttachmentSelectedForSync(mime, false, settings))
        }
    }

    @Test
    fun allCategoriesDefaultToDisabled() {
        val settings = emptyMap<String, String>()
        listOf("image/jpeg", "video/mp4", "audio/mpeg", "application/pdf").forEach { mime ->
            assertFalse(isAttachmentSelectedForSync(mime, true, settings))
        }
    }
}
