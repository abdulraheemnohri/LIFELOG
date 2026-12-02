package app.lifelog.security

import app.lifelog.data.DiaryRepository
import app.lifelog.domain.DiaryEntry
import app.lifelog.domain.FeatureRecord
import app.lifelog.domain.LifelogFeature
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNull
import kotlin.test.assertFailsWith

class VaultMetadataStoreTest {
    @Test fun savesLoadsAndClearsWrappedEnvelope() = runTest {
        val repository = InMemorySettingsRepository()
        val store = SettingsVaultMetadataStore(repository)
        val envelope = byteArrayOf(0x01, 0x02, 0x7f, 0xff.toByte())

        store.saveEnvelope(envelope)
        assertContentEquals(envelope, store.loadEnvelope())

        store.clearEnvelope()
        assertNull(store.loadEnvelope())
    }

    @Test fun rejectsOddLengthAndInvalidHex() = runTest {
        val repository = InMemorySettingsRepository()
        val store = SettingsVaultMetadataStore(repository)
        repository.writeSetting("security.vault.envelope.v1", "abc")
        assertFailsWith<IllegalArgumentException> { store.loadEnvelope() }

        repository.writeSetting("security.vault.envelope.v1", "0g")
        assertFailsWith<IllegalArgumentException> { store.loadEnvelope() }

        repository.writeSetting("security.vault.envelope.v1", "0z")
        assertFailsWith<IllegalArgumentException> { store.loadEnvelope() }
    }

    @Test fun rejectsOversizedEnvelope() = runTest {
        val store = SettingsVaultMetadataStore(InMemorySettingsRepository())
        assertFailsWith<IllegalArgumentException> {
            store.saveEnvelope(ByteArray(4097))
        }
    }

    private class InMemorySettingsRepository : DiaryRepository {
        private val settings = mutableMapOf<String, String>()
        override suspend fun listEntries(): List<DiaryEntry> = emptyList()
        override suspend fun saveEntry(entry: DiaryEntry) = Unit
        override suspend fun deleteEntry(id: String) = Unit
        override suspend fun readSettings(): Map<String, String> = settings.toMap()
        override suspend fun writeSetting(key: String, value: String) { settings[key] = value }
        override suspend fun listFeatureRecords(feature: LifelogFeature?): List<FeatureRecord> = emptyList()
        override suspend fun saveFeatureRecord(record: FeatureRecord) = Unit
        override suspend fun deleteFeatureRecord(id: String) = Unit
    }

    private fun runTest(block: suspend () -> Unit) {
        kotlinx.coroutines.runBlocking { block() }
    }
}
