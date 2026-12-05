package app.lifelog.security

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.lifelog.data.SqlDelightDiaryRepository
import app.lifelog.data.ManagedDiaryRepository
import app.lifelog.db.DiaryDatabase
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopAttachmentRepositoryTest {
    private fun repository(): ManagedDiaryRepository {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        DiaryDatabase.Schema.create(driver)
        val delegate = SqlDelightDiaryRepository(DiaryDatabase(driver))
        return object : ManagedDiaryRepository, app.lifelog.data.DiaryRepository by delegate {
            override val storageEngine: String = "test SQLite"
            override fun close() = driver.close()
        }
    }

    private suspend fun expectFailure(block: suspend () -> Unit) {
        try {
            block()
        } catch (_: Exception) {
            return
        }
        error("Expected operation to fail.")
    }

    @Test
    fun attachmentPayloadIsEncryptedBoundToEntryAndCanBeDeleted() = runTest {
        val vault = VaultEncryptedDiaryRepository(repository()) { System.currentTimeMillis() }
        vault.initialize()
        vault.createVault("desktop attachment test passphrase".toCharArray())

        val marker = "LIFELOG-PRIVATE-ATTACHMENT-" + System.nanoTime() + "-plaintext"
        val payload = marker.encodeToByteArray()
        val item = DesktopAttachmentRepository.add(
            vault, "entry-private", "private-note.txt", "text/plain", payload
        )
        try {
            val listed = DesktopAttachmentRepository.list(vault, "entry-private")
            assertEquals(item.id, listed.single().id)
            assertEquals("private-note.txt", listed.single().displayName)

            val files = File(System.getProperty("user.home"), ".lifelog/attachments-v1")
                .listFiles().orEmpty().filter { it.name.endsWith(".lifemedia") }
            assertTrue(files.isNotEmpty())
            assertTrue(files.none { file ->
                file.readBytes().toString(Charsets.ISO_8859_1).contains(marker)
            })

            expectFailure { DesktopAttachmentRepository.read(vault, "another-entry", item.id) }
            val restored = DesktopAttachmentRepository.read(vault, "entry-private", item.id)
            assertContentEquals(payload, restored)
            restored.fill(0)

            DesktopAttachmentRepository.delete(vault, "entry-private", item.id)
            assertTrue(DesktopAttachmentRepository.list(vault, "entry-private").isEmpty())
        } finally {
            payload.fill(0)
            runCatching { DesktopAttachmentRepository.deleteAll(vault, "entry-private") }
            vault.close()
        }
    }

    @Test
    fun rejectsEmptyAndOversizedPayloads() = runTest {
        val vault = VaultEncryptedDiaryRepository(repository()) { System.currentTimeMillis() }
        vault.initialize()
        vault.createVault("desktop attachment test passphrase".toCharArray())
        try {
            expectFailure {
                DesktopAttachmentRepository.add(vault, "entry", "empty.bin", "application/octet-stream", byteArrayOf())
            }
            expectFailure {
                DesktopAttachmentRepository.add(
                    vault, "entry", "too-large.bin", "application/octet-stream",
                    ByteArray(25 * 1024 * 1024 + 1)
                )
            }
        } finally {
            vault.close()
        }
    }
}
