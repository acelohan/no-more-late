package com.acelohan.nomorelate.ui

import android.media.AudioManager
import android.media.ToneGenerator

/** Short tones owned by the visible activity composition. */
internal class ForegroundSound {
    private var generator: ToneGenerator? = null

    fun play(tone: Int) {
        try {
            val player = generator ?: ToneGenerator(AudioManager.STREAM_ALARM, 70).also { generator = it }
            player.startTone(tone, 400)
        } catch (error: RuntimeException) {
            android.util.Log.w("CommuteSound", "Could not play reminder", error)
        }
    }

    fun stop() { generator?.stopTone() }

    fun release() {
        generator?.release()
        generator = null
    }
}
