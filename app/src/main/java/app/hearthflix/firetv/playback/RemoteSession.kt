package app.hearthflix.firetv.playback

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState

/** Tells Fire OS what is playing, so Alexa and the media keys can control it. */
class RemoteSession(context: Context, private val playback: PlayerController) {
    private val session = MediaSession(context, "HearthFlix").apply {
        setCallback(object : MediaSession.Callback() {
            override fun onPlay() = playback.setPlaying(true)
            override fun onPause() = playback.setPlaying(false)
            override fun onStop() = playback.close()
            override fun onSeekTo(pos: Long) = playback.seekTo(pos)
            override fun onRewind() = playback.seekBy(-SKIP_BACK_MS)
            override fun onFastForward() = playback.seekBy(SKIP_FORWARD_MS)
            override fun onSkipToNext() = playback.playNext()
        })
        isActive = true
    }

    fun describe(title: String, subtitle: String?, durationMs: Long) = session.setMetadata(
        MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)
            .build(),
    )

    fun update(playing: Boolean, buffering: Boolean, positionMs: Long, speed: Float) {
        val state = when {
            buffering -> PlaybackState.STATE_BUFFERING
            playing -> PlaybackState.STATE_PLAYING
            else -> PlaybackState.STATE_PAUSED
        }
        session.setPlaybackState(
            PlaybackState.Builder().setState(state, positionMs, if (playing && !buffering) speed else 0f).setActions(ACTIONS).build(),
        )
    }

    fun release() {
        session.isActive = false
        session.release()
    }

    private companion object {
        const val ACTIONS = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_REWIND or
            PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_SKIP_TO_NEXT
    }
}
