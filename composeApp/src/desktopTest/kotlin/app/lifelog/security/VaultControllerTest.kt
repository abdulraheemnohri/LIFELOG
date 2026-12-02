package app.lifelog.security

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails

class VaultControllerTest {
    @Test
    fun locksExplicitlyAndRejectsOperationsWhileLocked() {
        var now = 100L
        val controller = VaultController(nowMillis = { now }, idleTimeoutMillis = 1_000)
        val envelope = controller.create("correct horse battery staple".toCharArray())
        assertEquals(VaultState.UNLOCKED, controller.state)
        controller.lock()
        assertEquals(VaultState.LOCKED, controller.state)
        assertFails { controller.encryptRecord("diary_entry", "entry-1", 1, byteArrayOf(1)) }
        controller.unlock("correct horse battery staple".toCharArray(), envelope)
        assertEquals(VaultState.UNLOCKED, controller.state)
        now += 1_001
        assertEquals(VaultState.LOCKED, controller.state)
        assertFails { controller.decryptRecord("diary_entry", "entry-1", 1, byteArrayOf(1)) }
    }

    @Test
    fun successfulOperationsRefreshIdleDeadline() {
        var now = 10L
        val controller = VaultController(nowMillis = { now }, idleTimeoutMillis = 100)
        controller.create("correct horse battery staple".toCharArray())
        val plain = "my private entry".encodeToByteArray()
        val sealed = controller.encryptRecord("diary_entry", "entry-2", 1, plain)
        now += 90
        assertContentEquals(plain, controller.decryptRecord("diary_entry", "entry-2", 1, sealed))
        now += 90
        assertEquals(VaultState.UNLOCKED, controller.state)
        now += 101
        assertEquals(VaultState.LOCKED, controller.state)
    }

    @Test
    fun rejectsInvalidTimeoutAndWrongPassphrase() {
        assertFails { VaultController(nowMillis = { 0L }, idleTimeoutMillis = 0) }
        val controller = VaultController(nowMillis = { 0L })
        val envelope = controller.create("correct horse battery staple".toCharArray())
        controller.lock()
        assertFails { controller.unlock("wrong passphrase entirely".toCharArray(), envelope) }
        assertEquals(VaultState.LOCKED, controller.state)
    }
    @Test
    fun appliesUpdatedIdleTimeoutWithoutResettingLastActivity() {
        var now = 0L
        val controller = VaultController(nowMillis = { now }, idleTimeoutMillis = 60_000L)
        controller.create("correct horse battery staple".toCharArray())
        now = 70_000L
        controller.setIdleTimeoutMillis(120_000L)
        assertEquals(VaultState.UNLOCKED, controller.state)
        controller.setIdleTimeoutMillis(60_000L)
        assertEquals(VaultState.LOCKED, controller.state)
    }

    @Test
    fun rejectsAutoLockTimeoutOutsideOneToSixtyMinutes() {
        val controller = VaultController(nowMillis = { 0L })
        assertFails { controller.setIdleTimeoutMillis(59_999L) }
        assertFails { controller.setIdleTimeoutMillis(3_600_001L) }
        controller.setIdleTimeoutMillis(60_000L)
        controller.setIdleTimeoutMillis(3_600_000L)
    }

}
