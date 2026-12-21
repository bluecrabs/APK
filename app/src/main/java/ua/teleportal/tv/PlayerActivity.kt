package ua.teleportal.tv

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import org.json.JSONObject

class PlayerActivity : Activity() {
    private var player: ExoPlayer? = null
    private var episodeKey: String = ""
    private var playbackFinished = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val url = intent.getStringExtra(EXTRA_URL)
        if (url.isNullOrBlank() || !(url.startsWith("https://") || url.startsWith("http://"))) {
            Toast.makeText(this, "Ссылка на видеопоток не найдена", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        episodeKey = intent.getStringExtra(EXTRA_EPISODE_URL).orEmpty()
        val prefs = getSharedPreferences("watch_progress", MODE_PRIVATE)
        val progressKey = if (episodeKey.isNotBlank()) "position_${episodeKey.hashCode()}" else ""
        val savedPosition = if (progressKey.isNotBlank()) prefs.getLong(progressKey, 0L) else 0L

        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val view = PlayerView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            useController = true
            controllerAutoShow = true
        }
        frame.addView(view)
        setContentView(frame)

        val headers = linkedMapOf<String, String>()
        try {
            val json = JSONObject(intent.getStringExtra(EXTRA_HEADERS) ?: "{}")
            json.keys().forEach { key -> headers[key] = json.optString(key) }
        } catch (_: Exception) { }

        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(headers)

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .build()
            .also { exo ->
                view.player = exo
                exo.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED && episodeKey.isNotBlank()) {
                            playbackFinished = true
                            prefs.edit()
                                .putBoolean("watched_${episodeKey.hashCode()}", true)
                                .remove(progressKey)
                                .apply()
                        }
                    }
                    override fun onPlayerError(error: PlaybackException) {
                        Toast.makeText(
                            this@PlayerActivity,
                            "Не удалось запустить поток. Возможно, сайт требует дополнительной авторизации.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                })
                exo.setMediaItem(MediaItem.fromUri(url))
                exo.prepare()
                if (savedPosition > 5000L) exo.seekTo(savedPosition)
                exo.playWhenReady = true
            }
    }

    override fun onStop() {
        super.onStop()
        player?.let { exo ->
            if (episodeKey.isNotBlank() && !playbackFinished &&
                exo.playbackState != Player.STATE_ENDED && exo.currentPosition > 5000L) {
                getSharedPreferences("watch_progress", MODE_PRIVATE).edit()
                    .putLong("position_${episodeKey.hashCode()}", exo.currentPosition)
                    .apply()
            }
            exo.release()
        }
        player = null
    }

    companion object {
        const val EXTRA_URL = "ua.teleportal.tv.HLS_URL"
        const val EXTRA_HEADERS = "ua.teleportal.tv.HLS_HEADERS"
        const val EXTRA_EPISODE_URL = "ua.teleportal.tv.EPISODE_URL"
    }
}
