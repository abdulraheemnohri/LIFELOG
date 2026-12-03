package app.lifelog.security

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * One-shot, in-memory bridge for opening/sharing decrypted attachment content.
 *
 * No decrypted attachment is written to disk. A receiving app gets a temporary
 * read grant and bytes are streamed through a pipe, then wiped from this process.
 */
class AndroidAttachmentContentProvider : ContentProvider() {
    private data class Payload(
        val bytes: ByteArray,
        val mimeType: String,
        val displayName: String
    )

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? = payloads[uri.lastPathSegment]?.mimeType

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val payload = payloads[uri.lastPathSegment]
            ?: throw FileNotFoundException("This LIFELOG attachment link has expired.")
        val columns = projection?.map { it }?.toTypedArray()
            ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(columns)
        val values = columns.map { column ->
            when (column) {
                OpenableColumns.DISPLAY_NAME -> payload.displayName
                OpenableColumns.SIZE -> payload.bytes.size.toLong()
                else -> null
            }
        }.toTypedArray()
        cursor.addRow(values)
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("LIFELOG attachments are read-only.")
        val token = uri.lastPathSegment ?: throw FileNotFoundException("Invalid attachment link.")
        val payload = payloads.remove(token)
            ?: throw FileNotFoundException("This LIFELOG attachment link has expired.")
        val pipe = ParcelFileDescriptor.createPipe()
        thread(name = "lifelog-attachment-stream", isDaemon = true) {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { output ->
                    output.write(payload.bytes)
                    output.flush()
                }
            } catch (_: Exception) {
                runCatching { pipe[1].close() }
            } finally {
                payload.bytes.fill(0)
            }
        }
        return pipe[0]
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Read-only attachment provider.")

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Read-only attachment provider.")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Read-only attachment provider.")

    companion object {
        private val payloads = ConcurrentHashMap<String, Payload>()
        private const val PAYLOAD_TTL_MILLIS = 5 * 60 * 1000L

        fun register(context: Context, bytes: ByteArray, mimeType: String, displayName: String): Uri {
            require(bytes.isNotEmpty()) { "Attachment is empty." }
            val token = UUID.randomUUID().toString()
            val safeMime = mimeType.takeIf { it.matches(Regex("[A-Za-z0-9!#$&^_.+-]+/[A-Za-z0-9!#$&^_.+-]+")) }
                ?: "application/octet-stream"
            payloads[token] = Payload(bytes.copyOf(), safeMime, displayName.take(240))
            Handler(Looper.getMainLooper()).postDelayed({ payloads.remove(token)?.bytes?.fill(0) }, PAYLOAD_TTL_MILLIS)
            return Uri.Builder()
                .scheme("content")
                .authority("${context.packageName}.attachments")
                .appendPath("item")
                .appendPath(token)
                .build()
        }
    }
}
