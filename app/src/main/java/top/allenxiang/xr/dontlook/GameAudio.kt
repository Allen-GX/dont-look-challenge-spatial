package top.allenxiang.xr.dontlook

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool

internal class GameAudio(context: Context) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private val music = MediaPlayer.create(context, R.raw.pulse, attributes, AudioManager.AUDIO_SESSION_ID_GENERATE)
        ?.apply { isLooping = true; setVolume(.35f, .35f) }
    private val sounds = SoundPool.Builder().setAudioAttributes(attributes).setMaxStreams(2).build()
    private val chime = sounds.load(context, R.raw.chime, 1)
    private var active = false
    private var focused = false
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { state ->
            if (active) {
                focused = state == AudioManager.AUDIOFOCUS_GAIN
                if (focused) music?.start() else music?.pause()
            }
        }.build()

    fun resume() {
        if (active) return
        active = true
        focused = manager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (focused) music?.start()
    }

    fun nextPhoto() {
        if (active && focused) sounds.play(chime, .62f, .62f, 1, 0, 1f)
    }

    fun pause() {
        if (!active) return
        active = false
        music?.pause()
        sounds.autoPause()
        manager.abandonAudioFocusRequest(focus)
    }

    fun release() {
        pause()
        music?.release()
        sounds.release()
    }
}

// This pool belongs to the retained window. The last heart and victory cue
// can finish even when the Stage and its background music have been released.
internal class FeedbackSounds(context: Context) {
    private val sounds = SoundPool.Builder().setMaxStreams(2).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    ).build()
    private val heart = sounds.load(context, R.raw.heart_loss, 1)
    private val finish = sounds.load(context, R.raw.victory, 1)

    private val failure = sounds.load(context, R.raw.defeat, 1)

    fun defeat() { sounds.play(failure, .68f, .68f, 2, 0, 1f) }
    fun heartLost() { sounds.play(heart, .52f, .52f, 1, 0, 1f) }
    fun victory() { sounds.play(finish, .72f, .72f, 2, 0, 1f) }
    fun release() { sounds.release() }
}
