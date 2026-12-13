package com.example.smartm3uplayer

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

@OptIn(UnstableApi::class)
class MainActivity : AppCompatActivity() {

    private var playerView: PlayerView? = null
    private var player: ExoPlayer? = null
    private var currentStreamUrl: String? = null

    private val playerListener = object : Player.Listener {
        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                playerView?.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                playerView?.requestLayout()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        setContentView(R.layout.activity_main)

        playerView = resolvePlayerView()
        playerView?.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
    }

    private fun resolvePlayerView(): PlayerView? {
        val idByName = resources.getIdentifier("player_view", "id", packageName)
        if (idByName != 0) {
            findViewById<View>(idByName)?.let { return it as? PlayerView }
        }
        val rootView = findViewById<View>(android.R.id.content) ?: return null
        return findFirstPlayerView(rootView)
    }

    private fun findFirstPlayerView(view: View): PlayerView? {
        if (view is PlayerView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findFirstPlayerView(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun initializePlayer(streamUrl: String? = currentStreamUrl) {
        if (player == null) {
            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    2_500,
                    15_000,
                    1_000,
                    2_000
                )
                .build()

            player = ExoPlayer.Builder(this)
                .setLoadControl(loadControl)
                .build()
                .also { exoPlayer ->
                    playerView?.player = exoPlayer
                    exoPlayer.addListener(playerListener)
                    exoPlayer.playWhenReady = true
                }
        }

        val exoPlayer = player ?: return
        if (!streamUrl.isNullOrBlank() && streamUrl != currentStreamUrl) {
            currentStreamUrl = streamUrl
            exoPlayer.setMediaItem(MediaItem.fromUri(streamUrl))
            exoPlayer.prepare()
            playerView?.requestLayout()
        }
    }

    fun playChannel(streamUrl: String) {
        currentStreamUrl = null
        initializePlayer(streamUrl)
    }

    override fun onStart() {
        super.onStart()
        initializePlayer()
    }

    override fun onResume() {
        super.onResume()
        playerView?.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
        playerView?.requestLayout()
        player?.playWhenReady = true
    }

    override fun onPause() {
        super.onPause()
        player?.playWhenReady = false
    }

    override fun onStop() {
        super.onStop()
        releasePlayer()
    }

    private fun releasePlayer() {
        player?.let { exoPlayer ->
            exoPlayer.removeListener(playerListener)
            exoPlayer.release()
        }
        player = null
    }
}
