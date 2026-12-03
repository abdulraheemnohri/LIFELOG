package app.lifelog.media

import android.content.Context
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import java.io.IOException

/** Small in-memory audio player for authenticated attachment bytes; no plaintext media file. */
object AndroidAudioPlaybackDialog {
    fun show(context: Context, displayName: String, audioBytes: ByteArray) {
        val source = ByteArrayAudioSource(audioBytes)
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 12, 32, 8)
        }
        val time = TextView(context).apply { text = "Preparing audio…" }
        val seek = SeekBar(context).apply { isEnabled = false }
        layout.addView(time)
        layout.addView(seek)

        var player: MediaPlayer? = null
        var prepared = false
        val handler = Handler(Looper.getMainLooper())
        lateinit var dialog: AlertDialog
        val refresh = object : Runnable {
            override fun run() {
                val media = player
                if (prepared && media != null) {
                    if (!seek.isPressed) seek.progress = media.currentPosition
                    time.text = formatTime(media.currentPosition) + " / " + formatTime(media.duration)
                    if (media.isPlaying) handler.postDelayed(this, 250)
                }
            }
        }

        dialog = AlertDialog.Builder(context)
            .setTitle(displayName)
            .setView(layout)
            .setPositiveButton("Play", null)
            .setNegativeButton("Close", null)
            .create()
        dialog.setOnDismissListener {
            handler.removeCallbacks(refresh)
            runCatching { player?.stop() }
            runCatching { player?.release() }
            player = null
            runCatching { source.close() }
            audioBytes.fill(0)
        }
        dialog.setOnShowListener {
            val action = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            action.isEnabled = false
            action.setOnClickListener {
                val media = player ?: return@setOnClickListener
                if (media.isPlaying) {
                    media.pause()
                    action.text = "Resume"
                } else {
                    media.start()
                    action.text = "Pause"
                    handler.removeCallbacks(refresh)
                    handler.post(refresh)
                }
            }
            seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && prepared) player?.seekTo(progress)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
            try {
                player = MediaPlayer().apply {
                    setDataSource(source)
                    setOnPreparedListener { media ->
                        prepared = true
                        seek.max = media.duration.coerceAtLeast(1)
                        seek.isEnabled = true
                        time.text = "0:00 / " + formatTime(media.duration)
                        action.isEnabled = true
                    }
                    setOnCompletionListener {
                        action.text = "Replay"
                        seek.progress = 0
                        time.text = "0:00 / " + formatTime(it.duration)
                    }
                    setOnErrorListener { _, _, _ ->
                        time.text = "Audio playback failed. Try Open / share with another player."
                        action.isEnabled = false
                        true
                    }
                    prepareAsync()
                }
            } catch (error: Exception) {
                time.text = error.message ?: "Could not prepare audio playback."
            }
        }
        dialog.show()
    }

    private fun formatTime(milliseconds: Int): String {
        val total = (milliseconds / 1000).coerceAtLeast(0)
        return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
    }

    private class ByteArrayAudioSource(private val data: ByteArray) : MediaDataSource() {
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position < 0 || offset < 0 || size < 0 || offset + size > buffer.size) {
                throw IOException("Invalid audio read range.")
            }
            if (position >= data.size) return -1
            val count = minOf(size, data.size - position.toInt())
            System.arraycopy(data, position.toInt(), buffer, offset, count)
            return count
        }
        override fun getSize(): Long = data.size.toLong()
        override fun close() = Unit
    }
}
