package app.lifelog.security

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VaultStartupPolicyTest {
    @Test
    fun unconfiguredVaultRequiresSetupBeforePrivateDataLoads() {
        val state = VaultStartupPolicy.initialState(vaultConfigured = false)

        assertFalse(state.vaultUnlocked)
        assertTrue(state.vaultSetupRequested)
    }

    @Test
    fun configuredVaultStartsLockedAndDoesNotShowCreationSetup() {
        val state = VaultStartupPolicy.initialState(vaultConfigured = true)

        assertFalse(state.vaultUnlocked)
        assertFalse(state.vaultSetupRequested)
    }
}
