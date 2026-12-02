package app.lifelog.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A locally trusted peer. Fingerprint is the SHA-256 fingerprint of its authenticated identity key. */
data class TrustedSyncDevice(
    val deviceId: String,
    val displayName: String,
    val identityFingerprint: String,
    val trustedAtEpochMillis: Long,
    val lastSeenEpochMillis: Long?,
    val lastSyncEpochMillis: Long?,
    val transports: Set<String>
)

/**
 * Android-only encrypted persistence for trusted peer metadata.
 *
 * This store must only be written after a future authenticated handshake AND explicit user
 * approval. It deliberately does not persist pairing invite tokens or vault master keys.
 */
class AndroidTrustedDeviceStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun list(): List<TrustedSyncDevice> = synchronized(lock) {
        val encoded = preferences.getString(DATA_KEY, null) ?: return@synchronized emptyList()
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        val plaintext = decrypt(bytes)
        try { decode(plaintext) } finally { plaintext.fill(0) }
    }

    @Synchronized
    fun trustAfterVerifiedHandshake(device: TrustedSyncDevice, userApproved: Boolean) = synchronized(lock) {
        require(userApproved) { "The user must approve this device before it is trusted." }
        require(device.deviceId.matches(Regex("[A-Za-z0-9_-]{8,80}"))) { "Invalid peer device ID." }
        require(device.displayName.isNotBlank() && device.displayName.length <= 80) { "Invalid device name." }
        require(device.identityFingerprint.matches(Regex("(?i)([0-9a-f]{2}:?){32}"))) { "Expected a SHA-256 identity fingerprint." }
        require(device.trustedAtEpochMillis > 0L) { "Invalid trust timestamp." }
        val current = list().associateBy { it.deviceId }.toMutableMap()
        current[device.deviceId] = device.copy(
            identityFingerprint = device.identityFingerprint.uppercase(),
            transports = device.transports.filter { it in ALLOWED_TRANSPORTS }.toSet()
        )
        persist(current.values.toList())
    }

    @Synchronized
    fun updateLastSeen(deviceId: String, timestamp: Long) = synchronized(lock) {
        val current = list().map { if (it.deviceId == deviceId) it.copy(lastSeenEpochMillis = timestamp) else it }
        persist(current)
    }

    @Synchronized
    fun updateLastSync(deviceId: String, timestamp: Long) = synchronized(lock) {
        val current = list().map { if (it.deviceId == deviceId) it.copy(lastSyncEpochMillis = timestamp) else it }
        persist(current)
    }

    @Synchronized
    fun forget(deviceId: String) = synchronized(lock) {
        persist(list().filterNot { it.deviceId == deviceId })
    }

    private fun persist(devices: List<TrustedSyncDevice>) {
        val plaintext = encode(devices)
        try {
            val encrypted = encrypt(plaintext)
            val encoded = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            check(preferences.edit().putString(DATA_KEY, encoded).commit()) { "Could not save trusted devices." }
            encrypted.fill(0)
        } finally { plaintext.fill(0) }
    }

    private fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val nonce = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        return ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { out ->
                out.writeInt(FORMAT_VERSION); out.writeInt(nonce.size); out.write(nonce)
                out.writeInt(ciphertext.size); out.write(ciphertext)
            }
            bytes.toByteArray()
        }.also { ciphertext.fill(0) }
    }

    private fun decrypt(envelope: ByteArray): ByteArray {
        DataInputStream(ByteArrayInputStream(envelope)).use { input ->
            require(input.readInt() == FORMAT_VERSION) { "Unsupported trusted-device store version." }
            val nonceSize = input.readInt()
            require(nonceSize == 12) { "Invalid trusted-device encryption nonce." }
            val nonce = ByteArray(nonceSize).also(input::readFully)
            val size = input.readInt()
            require(size in 16..MAX_STORE_BYTES) { "Invalid trusted-device store length." }
            val ciphertext = ByteArray(size).also(input::readFully)
            require(input.read() == -1) { "Unexpected trailing trusted-device data." }
            return try {
                Cipher.getInstance("AES/GCM/NoPadding").run {
                    init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, nonce))
                    doFinal(ciphertext)
                }
            } finally { nonce.fill(0); ciphertext.fill(0) }
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encode(devices: List<TrustedSyncDevice>): ByteArray =
        ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { out ->
                out.writeInt(devices.size)
                devices.sortedBy { it.deviceId }.forEach { d ->
                    out.writeBoundedString(d.deviceId, 80)
                    out.writeBoundedString(d.displayName, 80)
                    out.writeBoundedString(d.identityFingerprint, 96)
                    out.writeLong(d.trustedAtEpochMillis)
                    out.writeNullableLong(d.lastSeenEpochMillis)
                    out.writeNullableLong(d.lastSyncEpochMillis)
                    val transports = d.transports.filter { it in ALLOWED_TRANSPORTS }.sorted()
                    out.writeInt(transports.size)
                    transports.forEach { out.writeBoundedString(it, 24) }
                }
            }
            bytes.toByteArray()
        }

    private fun decode(bytes: ByteArray): List<TrustedSyncDevice> =
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            val count = input.readInt()
            require(count in 0..MAX_DEVICES) { "Invalid trusted-device count." }
            val devices = List(count) {
                val id = input.readBoundedString(80)
                val name = input.readBoundedString(80)
                val fingerprint = input.readBoundedString(96)
                val trustedAt = input.readLong()
                val lastSeen = input.readNullableLong()
                val lastSync = input.readNullableLong()
                val transportCount = input.readInt()
                require(transportCount in 0..ALLOWED_TRANSPORTS.size) { "Invalid transport count." }
                val transports = List(transportCount) { input.readBoundedString(24) }.toSet()
                require(transports.all { it in ALLOWED_TRANSPORTS }) { "Unknown transport in trusted-device store." }
                TrustedSyncDevice(id, name, fingerprint, trustedAt, lastSeen, lastSync, transports)
            }
            require(input.read() == -1) { "Unexpected trailing trusted-device payload." }
            devices
        }

    private fun DataOutputStream.writeBoundedString(value: String, max: Int) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        require(bytes.size in 1..max * 4)
        writeInt(bytes.size); write(bytes); bytes.fill(0)
    }
    private fun DataInputStream.readBoundedString(max: Int): String {
        val length = readInt()
        require(length in 1..max * 4)
        val bytes = ByteArray(length).also(::readFully)
        return try { bytes.toString(Charsets.UTF_8) } finally { bytes.fill(0) }
    }
    private fun DataOutputStream.writeNullableLong(value: Long?) {
        writeBoolean(value != null); if (value != null) writeLong(value)
    }
    private fun DataInputStream.readNullableLong(): Long? = if (readBoolean()) readLong() else null

    private companion object {
        const val PREFS = "lifelog_trusted_devices"
        const val DATA_KEY = "encrypted_registry_v1"
        const val KEY_ALIAS = "lifelog.trusted.devices.aesgcm.v1"
        const val FORMAT_VERSION = 1
        const val MAX_DEVICES = 100
        const val MAX_STORE_BYTES = 512 * 1024
        val lock = Any()
        val ALLOWED_TRANSPORTS = setOf("wifi", "hotspot", "bluetooth", "usb")
    }
}
