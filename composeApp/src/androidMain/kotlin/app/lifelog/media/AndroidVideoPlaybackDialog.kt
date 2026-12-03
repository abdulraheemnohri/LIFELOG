package app.lifelog.media

import android.app.AlertDialog
import android.content.Context
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import java.io.IOException

/** Plays an encrypted attachment after decrypting it into bounded, transient memory only. */
object AndroidVideoPlaybackDialog {
    fun show(context: Context, displayName: String, videoBytes: ByteArray) {
        val source = ByteArrayVideoSource(videoBytes)
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 12, 24, 8)
        }
        val surface = SurfaceView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (context.resources.displayMetrics.density * 220).toInt()
            )
        }
        val status = TextView(context).apply { text = "Preparing video…" }
        val seek = SeekBar(context).apply { isEnabled = false }
        layout.addView(surface)
        layout.addView(status)
        layout.addView(seek)

        val handler = Handler(Looper.getMainLooper())
        var player: MediaPlayer? = null
        var prepared = false
        var finished = false
        lateinit var dialog: AlertDialog
        val update = object : Runnable {
            override fun run() {
                val media = player
                if (!finished && prepared && media != null) {
                    if (!seek.isPressed) seek.progress = media.currentPosition
                    status.text = formatTime(media.currentPosition) + " / " + formatTime(media.duration)
                    if (media.isPlaying) handler.postDelayed(this, 250)
                }
            }
        }
        val surfaceCallback = object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                if (player != null || finished) return
                try {
                    player = MediaPlayer().apply {
                        setDataSource(source)
                        setDisplay(holder)
                        setOnPreparedListener { media ->
                            prepared = true
                            seek.max = media.duration.coerceAtLeast(1)
                            seek.isEnabled = true
                            status.text = "0:00 / " + formatTime(media.duration)
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                        }
                        setOnCompletionListener {
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).text = "Replay"
                            seek.progress = 0
                            status.text = "0:00 / " + formatTime(it.duration)
                        }
                        setOnErrorListener { _, _, _ ->
                            status.text = "Video playback failed. Try Open / share with another player."
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                            true
                        }
                        prepareAsync()
                    }
                } catch (error: Exception) {
                    status.text = error.message ?: "Could not prepare video."
                }
            }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
            override fun surfaceDestroyed(holder: SurfaceHolder) {
                handler.removeCallbacks(update)
                runCatching { player?.stop() }
                runCatching { player?.release() }
                player = null
                prepared = false
            }
        }
        surface.holder.addCallback(surfaceCallback)
        dialog = AlertDialog.Builder(context)
            .setTitle(displayName)
            .setView(layout)
            .setPositiveButton("Play", null)
            .setNegativeButton("Close", null)
            .create()
        dialog.setOnDismissListener {
            finished = true
            handler.removeCallbacks(update)
            surface.holder.removeCallback(surfaceCallback)
            runCatching { player?.stop() }
            runCatching { player?.release() }
            player = null
            runCatching { source.close() }
            videoBytes.fill(0)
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
                    if (prepared && media.currentPosition >= media.duration - 300) media.seekTo(0)
                    media.start()
                    action.text = "Pause"
                    handler.removeCallbacks(update)
                    handler.post(update)
                }
            }
            seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && prepared) player?.seekTo(progress)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }
        dialog.show()
    }

    private fun formatTime(milliseconds: Int): String {
        val total = (milliseconds / 1000).coerceAtLeast(0)
        return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
    }

    private class ByteArrayVideoSource(private val data: ByteArray) : MediaDataSource() {
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position < 0 || offset < 0 || size < 0 || offset + size > buffer.size) {
                throw IOException("Invalid video read range.")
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
