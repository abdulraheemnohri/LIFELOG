package app.lifelog.security

import app.lifelog.data.ManagedDiaryRepository
import app.lifelog.domain.DiaryEntry
import app.lifelog.domain.FeatureRecord
import app.lifelog.domain.LifelogFeature
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Clock
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DesktopBookmarkAttachmentRepositoryTest {
    @Test
    fun bookmarkFilesAreEncryptedListedAndDeletedWithVaultMetadata() = runTest {
        val root = Files.createTempDirectory("lifelog-desktop-attachment-test").toFile()
        val backing = InMemoryManagedRepository()
        val vault = VaultEncryptedDiaryRepository(backing) { System.currentTimeMillis() }
        val passphrase = "test-passphrase-2026".toCharArray()
        try {
            vault.initialize()
            vault.createVault(passphrase)
            val bookmark = FeatureRecord(
                id = "bookmark-test-1",
                feature = LifelogFeature.BOOKMARKS,
                title = "Offline reference",
                createdAt = Clock.System.now()
            )
            vault.saveFeatureRecord(bookmark)

            val source = File(root, "reference.pdf").apply {
                writeBytes("%PDF-1.4\nprivate sample payload\n".encodeToByteArray())
            }
            val encryptedDirectory = File(root, "encrypted")
            val attachments = DesktopBookmarkAttachmentRepository(encryptedDirectory)

            val added = attachments.add(vault, bookmark.id, source)
            assertEquals("application/pdf", added.mimeType)
            assertEquals(source.length(), added.sizeBytes)
            assertEquals(listOf(added), attachments.list(vault, bookmark.id))
            val storageReport = attachments.repairStorageAndGetReport(vault)
            assertEquals(1, storageReport.attachmentCount)
            assertEquals(source.length(), storageReport.totalBytes)
            assertEquals(0, storageReport.removedMissingMetadata)
            assertEquals(0, storageReport.removedOrphanFiles)

            val storedFiles = encryptedDirectory.listFiles().orEmpty()
            assertEquals(1, storedFiles.size)
            assertFalse(storedFiles.single().readBytes().decodeToString().contains("private sample payload"))

            val persisted = vault.listFeatureRecords(LifelogFeature.BOOKMARKS).single()
            assertTrue(persisted.tags.any { it.startsWith("bookmark-attachment-v1:") })
            assertTrue(backing.featureRecords.single().title.startsWith("LIFEENC1:"))
            assertTrue(backing.featureRecords.single().tags.isEmpty())

            attachments.delete(vault, bookmark.id, added.id)
            assertTrue(attachments.list(vault, bookmark.id).isEmpty())
            assertTrue(encryptedDirectory.listFiles().orEmpty().isEmpty())
        } finally {
            passphrase.fill('\u0000')
            vault.close()
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsFilesWhoseContentsDoNotMatchSupportedFormats() = runTest {
        val root = Files.createTempDirectory("lifelog-desktop-attachment-invalid-test").toFile()
        val backing = InMemoryManagedRepository()
        val vault = VaultEncryptedDiaryRepository(backing) { System.currentTimeMillis() }
        val passphrase = "test-passphrase-2026".toCharArray()
        try {
            vault.initialize()
            vault.createVault(passphrase)
            val bookmark = FeatureRecord(
                id = "bookmark-invalid-test",
                feature = LifelogFeature.BOOKMARKS,
                title = "Invalid file",
                createdAt = Clock.System.now()
            )
            vault.saveFeatureRecord(bookmark)
            val fakePdf = File(root, "not-a-real-pdf.pdf").apply {
                writeText("This is plain text with a misleading extension.")
            }
            val attachments = DesktopBookmarkAttachmentRepository(File(root, "encrypted"))
            assertFailsWith<IllegalArgumentException> {
                attachments.add(vault, bookmark.id, fakePdf)
            }
            assertTrue(attachments.list(vault, bookmark.id).isEmpty())
            assertTrue(File(root, "encrypted").listFiles().orEmpty().isEmpty())
        } finally {
            passphrase.fill('\\u0000')
            vault.close()
            root.deleteRecursively()
        }
    }

    private class InMemoryManagedRepository : ManagedDiaryRepository {
        override val storageEngine: String = "in-memory test repository"
        val featureRecords = mutableMapOf<String, FeatureRecord>()
        private val settings = mutableMapOf<String, String>()

        override suspend fun listEntries(): List<DiaryEntry> = emptyList()
        override suspend fun saveEntry(entry: DiaryEntry) = Unit
        override suspend fun deleteEntry(id: String) = Unit
        override suspend fun readSettings(): Map<String, String> = settings.toMap()
        override suspend fun writeSetting(key: String, value: String) { settings[key] = value }
        override suspend fun listFeatureRecords(feature: LifelogFeature?): List<FeatureRecord> =
            featureRecords.values.filter { feature == null || it.feature == feature }
        override suspend fun saveFeatureRecord(record: FeatureRecord) {
            featureRecords[record.id] = record
        }
        override suspend fun deleteFeatureRecord(id: String) {
            featureRecords.remove(id)
        }
        override fun close() = Unit
    }
}
