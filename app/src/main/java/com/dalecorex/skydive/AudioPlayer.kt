package com.dalecorex.skydive

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack

class AudioPlayer {
    private var audioTrack: AudioTrack? = null

    @Synchronized
    fun play(sampleRate: Int, samples: FloatArray) {
        stop()
        if (samples.isEmpty()) return
        val channelConfig = AudioFormat.CHANNEL_OUT_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuffer = AudioTrack.getMinBufferSize(sampleRate, channelConfig, encoding)
        val bufferSize = maxOf(minBuffer, samples.size * 2)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(encoding)
                .setSampleRate(sampleRate)
                .setChannelMask(channelConfig)
                .build())
            .setBufferSizeInBytes(bufferSize)
            .build()
        val pcm = ShortArray(samples.size) { index ->
            (samples[index].coerceIn(-1.0f, 1.0f) * Short.MAX_VALUE).toInt().toShort()
        }
        track.write(pcm, 0, pcm.size)
        track.play()
        audioTrack = track
    }

    @Synchronized
    fun stop() {
        val track = audioTrack ?: return
        audioTrack = null
        runCatching { track.stop() }
        track.release()
    }
}
