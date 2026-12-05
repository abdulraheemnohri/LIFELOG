package app.lifelog.security

/**
 * Initial UI state for the local vault.
 *
 * Private records must not be loaded into the UI before an existing vault is unlocked
 * or a new vault is created. The user may explicitly opt into unencrypted mode from
 * the setup gate; that opt-out is not the default.
 */
data class VaultStartupState(
    val vaultUnlocked: Boolean,
    val vaultSetupRequested: Boolean
)

object VaultStartupPolicy {
    fun initialState(vaultConfigured: Boolean): VaultStartupState =
        VaultStartupState(
            vaultUnlocked = false,
            vaultSetupRequested = !vaultConfigured
        )
}
