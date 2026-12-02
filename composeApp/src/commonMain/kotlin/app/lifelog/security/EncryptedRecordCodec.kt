package app.lifelog.security

/**
 * Authenticated record payload envelope. This codec is deliberately storage-agnostic:
 * repositories must call it before persisting sensitive fields and must keep the record
 * identity stable. Metadata is authenticated as AAD, not encrypted by this class.
 */
class EncryptedRecordCodec(private val crypto: VaultCrypto = createVaultCrypto()) {
    fun encrypt(
        masterKey: ByteArray,
        table: String,
        recordId: String,
        schemaVersion: Int,
        plaintext: ByteArray
    ): ByteArray {
        validate(masterKey, table, recordId, schemaVersion)
        require(plaintext.isNotEmpty()) { "Record payload must not be empty." }
        val sealed = crypto.encrypt(masterKey, plaintext, associatedData(table, recordId, schemaVersion))
        require(sealed.size >= NONCE_BYTES + TAG_BYTES) { "Crypto provider returned a malformed ciphertext." }
        return MAGIC + byteArrayOf(FORMAT_VERSION.toByte()) + sealed
    }

    fun decrypt(
        masterKey: ByteArray,
        table: String,
        recordId: String,
        schemaVersion: Int,
        envelope: ByteArray
    ): ByteArray {
        validate(masterKey, table, recordId, schemaVersion)
        require(envelope.size >= HEADER_BYTES + NONCE_BYTES + TAG_BYTES) {
            "Encrypted record is truncated."
        }
        require(envelope.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            "Not a LIFELOG encrypted record."
        }
        require(envelope[MAGIC.size].toInt() == FORMAT_VERSION) {
            "Unsupported encrypted-record format."
        }
        val sealed = envelope.copyOfRange(HEADER_BYTES, envelope.size)
        return crypto.decrypt(masterKey, sealed, associatedData(table, recordId, schemaVersion))
    }

    private fun validate(key: ByteArray, table: String, id: String, version: Int) {
        require(key.size == KEY_BYTES) { "Vault master key must be 256 bits." }
        require(table.isNotBlank() && table.length <= MAX_IDENTIFIER_LENGTH) { "Invalid record table." }
        require(id.isNotBlank() && id.length <= MAX_IDENTIFIER_LENGTH) { "Invalid record ID." }
        require(version > 0) { "Schema version must be positive." }
    }

    /** Length-prefixed UTF-8 fields avoid delimiter ambiguity in authenticated metadata. */
    private fun associatedData(table: String, id: String, version: Int): ByteArray {
        val tableBytes = table.encodeToByteArray()
        val idBytes = id.encodeToByteArray()
        return buildList {
            addAll(AAD_DOMAIN.toList())
            addAll(intBytes(version).toList())
            addAll(intBytes(tableBytes.size).toList())
            addAll(tableBytes.toList())
            addAll(intBytes(idBytes.size).toList())
            addAll(idBytes.toList())
        }.toByteArray()
    }

    private fun intBytes(value: Int) = byteArrayOf(
        (value ushr 24).toByte(), (value ushr 16).toByte(),
        (value ushr 8).toByte(), value.toByte()
    )

    private companion object {
        val MAGIC = byteArrayOf(0x4c, 0x52, 0x45, 0x43)
        val AAD_DOMAIN = "LIFELOG|RECORD|v1".encodeToByteArray()
        const val FORMAT_VERSION = 1
        const val HEADER_BYTES = 5
        const val KEY_BYTES = 32
        const val NONCE_BYTES = 12
        const val TAG_BYTES = 16
        const val MAX_IDENTIFIER_LENGTH = 256
    }
}
