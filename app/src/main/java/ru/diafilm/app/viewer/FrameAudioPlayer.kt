package ru.diafilm.app.viewer

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import ru.diafilm.app.source.buildHttpClient

/** Plays the audio fragment belonging to the currently displayed frame. */
@androidx.annotation.OptIn(UnstableApi::class)
class FrameAudioPlayer(
    context: Context,
    onFragmentEnded: () -> Unit = {}
) : AutoCloseable {
    var onFragmentEnded: () -> Unit = onFragmentEnded

    private val player = ExoPlayer.Builder(context)
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(
                DefaultDataSource.Factory(
                    context,
                    OkHttpDataSource.Factory(buildHttpClient(context, timeoutSeconds = 45))
                )
            )
        )
        .build()
        .also { exo ->
        exo.setAudioAttributes(
            AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .setUsage(C.USAGE_MEDIA)
                .build(),
            /* handleAudioFocus = */ true
        )
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) this@FrameAudioPlayer.onFragmentEnded()
            }
        })
    }

    fun play(url: String?) {
        if (url.isNullOrBlank()) {
            player.stop()
            player.clearMediaItems()
            return
        }
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
        player.playWhenReady = true
    }

    fun pause() = player.pause()
    fun resume() { player.play() }
    fun stop() { player.stop(); player.clearMediaItems() }
    fun isPlaying(): Boolean = player.isPlaying
    override fun close() = player.release()
}
