package app.lifelog.security

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFails
import kotlin.test.assertNotEquals

class VaultManagerTest {
    @Test
    fun createsAndUnlocksWrappedVaultKey() {
        val manager = VaultManager()
        val created = manager.create("correct horse battery staple".toCharArray())
        val unlocked = manager.unlock("correct horse battery staple".toCharArray(), created.envelope)
        created.session.useKey { createdKey -> unlocked.useKey { unlockedKey -> assertContentEquals(createdKey, unlockedKey) } }
        created.session.destroy()
        unlocked.destroy()
    }

    @Test
    fun rejectsWrongPassphraseAndClearsInputBuffer() {
        val manager = VaultManager()
        val created = manager.create("correct horse battery staple".toCharArray())
        val wrong = "wrong passphrase entirely".toCharArray()
        assertFails { manager.unlock(wrong, created.envelope) }
        assertContentEquals(CharArray(wrong.size) { '\u0000' }, wrong)
        created.session.destroy()
    }

    @Test
    fun createAndUnlockClearCallerPassphraseArrays() {
        val manager = VaultManager()
        val createPassphrase = "correct horse battery staple".toCharArray()
        val created = manager.create(createPassphrase)
        assertContentEquals(CharArray(createPassphrase.size) { '\u0000' }, createPassphrase)

        val unlockPassphrase = "correct horse battery staple".toCharArray()
        val unlocked = manager.unlock(unlockPassphrase, created.envelope)
        assertContentEquals(CharArray(unlockPassphrase.size) { '\u0000' }, unlockPassphrase)

        created.session.destroy()
        unlocked.destroy()
    }

    @Test
    fun createsDifferentSaltAndNonceForEachVault() {
        val manager = VaultManager()
        val first = manager.create("correct horse battery staple".toCharArray())
        val second = manager.create("correct horse battery staple".toCharArray())
        assertNotEquals(first.envelope.toList(), second.envelope.toList())
        first.session.destroy()
        second.session.destroy()
    }

    @Test
    fun passphraseChangePreservesMasterKeyAndRejectsOldPassphrase() {
        val manager = VaultManager()
        val created = manager.create("original passphrase strong".toCharArray())
        val changed = manager.changePassphrase(
            "original passphrase strong".toCharArray(),
            "replacement passphrase strong".toCharArray(),
            created.envelope
        )
        val unlocked = manager.unlock("replacement passphrase strong".toCharArray(), changed)
        created.session.useKey { original -> unlocked.useKey { replacement -> assertContentEquals(original, replacement) } }
        assertFails { manager.unlock("original passphrase strong".toCharArray(), changed) }
        created.session.destroy()
        unlocked.destroy()
    }

    @Test
    fun rejectsTamperedEnvelope() {
        val manager = VaultManager()
        val created = manager.create("correct horse battery staple".toCharArray())
        val altered = created.envelope.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        assertFails { manager.unlock("correct horse battery staple".toCharArray(), altered) }
        created.session.destroy()
    }
}
