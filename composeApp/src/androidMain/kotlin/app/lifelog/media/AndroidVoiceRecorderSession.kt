package app.lifelog.media

import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

/**
 * Records AAC/M4A directly into a pipe drained into memory. No plaintext recording file is
 * created. Caller must promptly pass the returned bytes to the encrypted attachment store
 * and wipe them. Recording is limited to ten minutes and the attachment-size bound.
 */
class AndroidVoiceRecorderSession {
    private var recorder: MediaRecorder? = null
    private var pipeRead: ParcelFileDescriptor? = null
    private var pipeWrite: ParcelFileDescriptor? = null
    private var reader: Thread? = null
    private val output = ByteArrayOutputStream()
    private val readerFailure = AtomicReference<Throwable?>(null)
    private var startedAt = 0L
    private var active = false

    @Synchronized
    fun start() {
        check(!active) { "Voice recording is already active." }
        val pipe = ParcelFileDescriptor.createPipe()
        pipeRead = pipe[0]
        pipeWrite = pipe[1]
        reader = Thread({
            try {
                FileInputStream(requireNotNull(pipeRead).fileDescriptor).use { input ->
                    val buffer = ByteArray(16 * 1024)
                    try {
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            synchronized(output) {
                                if (readerFailure.get() != null) {
                                    // Keep draining the pipe after a limit/error so MediaRecorder
                                    // cannot deadlock on a full pipe while the user stops capture.
                                } else if (output.size().toLong() + count > MAX_BYTES) {
                                    readerFailure.compareAndSet(null, IOException("Voice recording exceeded the 25 MiB attachment limit."))
                                } else {
                                    output.write(buffer, 0, count)
                                }
                            }
                        }
                    } finally {
                        buffer.fill(0)
                    }
                }
            } catch (error: Throwable) {
                readerFailure.set(error)
            }
        }, "LIFELOG-voice-pipe").apply { isDaemon = true; start() }

        val media = MediaRecorder()
        try {
            media.setAudioSource(MediaRecorder.AudioSource.MIC)
            media.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            media.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            media.setAudioChannels(1)
            media.setAudioSamplingRate(44_100)
            media.setAudioEncodingBitRate(64_000)
            media.setOutputFile(requireNotNull(pipeWrite).fileDescriptor)
            media.prepare()
            media.start()
            recorder = media
            startedAt = System.currentTimeMillis()
            active = true
        } catch (error: Throwable) {
            runCatching { media.release() }
            closePipe()
            throw error
        }
    }

    @Synchronized
    fun stop(): ByteArray {
        check(active) { "Voice recording is not active." }
        check(System.currentTimeMillis() - startedAt <= MAX_DURATION_MS) {
            "Voice recording reached the ten-minute limit. Stop and save it now."
        }
        active = false
        val media = recorder
        recorder = null
        var stopFailure: Throwable? = null
        try {
            media?.stop()
        } catch (error: Throwable) {
            stopFailure = error
        } finally {
            media?.release()
            runCatching { pipeWrite?.close() }
            pipeWrite = null
        }
        reader?.join(10_000)
        if (reader?.isAlive == true) {
            closePipe()
            reader?.join(1_000)
            synchronized(output) { output.reset() }
            reader = null
            throw IOException("Audio stream did not finish safely.")
        }
        reader = null
        runCatching { pipeRead?.close() }
        pipeRead = null
        val failure = readerFailure.get() ?: stopFailure
        if (failure != null) {
            synchronized(output) { output.reset() }
            throw IOException("Could not capture voice recording.", failure)
        }
        val bytes = synchronized(output) { output.toByteArray() }
        synchronized(output) { output.reset() }
        require(bytes.isNotEmpty()) { "Recording was empty. Please try again." }
        return bytes
    }

    @Synchronized
    fun cancel() {
        active = false
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        closePipe()
        reader?.join(2_000)
        reader = null
        synchronized(output) { output.reset() }
    }

    private fun closePipe() {
        runCatching { pipeWrite?.close() }
        runCatching { pipeRead?.close() }
        pipeWrite = null
        pipeRead = null
    }

    companion object {
        const val MAX_BYTES = 25 * 1024 * 1024
        const val MAX_DURATION_MS = 10 * 60 * 1000L
    }
}
