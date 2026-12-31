/*
 * ConnectBot: simple, powerful, open-source SSH client for Android
 * Copyright 2026 Kenny Root
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.connectbot.service

import android.content.SharedPreferences
import android.content.res.Resources
import android.media.AudioAttributes
import android.media.MediaPlayer
import org.connectbot.R
import org.connectbot.util.PreferenceConstants
import timber.log.Timber
import java.io.IOException

/**
 * Manages terminal bell playback across asynchronous preparation and player replacement.
 */
internal class BellMediaPlayer {
    private var mediaPlayer: MediaPlayer? = null
    private var mediaPlayerPrepared = false
    private var mediaPlayerStartPending = false

    val isEnabled: Boolean
        get() = mediaPlayer != null

    fun enable(res: Resources, prefs: SharedPreferences) {
        disable()

        val player = MediaPlayer()
        mediaPlayer = player
        mediaPlayerPrepared = false
        mediaPlayerStartPending = false

        player.setOnPreparedListener { preparedPlayer ->
            if (mediaPlayer === preparedPlayer) {
                mediaPlayerPrepared = true
                if (mediaPlayerStartPending) {
                    mediaPlayerStartPending = false
                    startMediaPlayer(preparedPlayer)
                }
            }
        }
        player.setOnErrorListener { errorPlayer, what, extra ->
            Timber.w("Bell media player error: what=%d extra=%d", what, extra)
            releaseMediaPlayer(errorPlayer)
            true
        }

        val volume = prefs.getFloat(
            PreferenceConstants.BELL_VOLUME,
            PreferenceConstants.DEFAULT_BELL_VOLUME,
        )

        val audioAttributes = AudioAttributes.Builder()
            // Use USAGE_NOTIFICATION for sounds that signal an event
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            // Use CONTENT_TYPE_SONIFICATION for non-music/non-speech sounds (like notifications or alarms)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        player.setAudioAttributes(audioAttributes)

        try {
            player.isLooping = false
            res.openRawResourceFd(R.raw.bell).use { file ->
                player.setDataSource(
                    file.fileDescriptor,
                    file.startOffset,
                    file.length,
                )
            }
            player.setVolume(volume, volume)
            player.prepareAsync()
        } catch (e: IOException) {
            Timber.e(e, "Error setting up bell media player")
            releaseMediaPlayer(player)
        }
    }

    fun setEnabled(enabled: Boolean, res: Resources, prefs: SharedPreferences) {
        if (enabled) {
            if (!isEnabled) {
                enable(res, prefs)
            }
        } else {
            disable()
        }
    }

    fun disable() {
        mediaPlayer?.let(::releaseMediaPlayer)
    }

    fun play() {
        mediaPlayer?.let { player ->
            if (mediaPlayerPrepared) {
                startMediaPlayer(player)
            } else {
                mediaPlayerStartPending = true
            }
        }
    }

    fun updateVolume(prefs: SharedPreferences) {
        val volume = prefs.getFloat(
            PreferenceConstants.BELL_VOLUME,
            PreferenceConstants.DEFAULT_BELL_VOLUME,
        )
        setVolume(volume)
    }

    fun setVolume(volume: Float) {
        mediaPlayer?.setVolume(volume, volume)
    }

    private fun startMediaPlayer(player: MediaPlayer) {
        try {
            player.seekTo(0)
            player.start()
        } catch (e: IllegalStateException) {
            Timber.e(e, "Error starting bell media player")
            releaseMediaPlayer(player)
        }
    }

    private fun releaseMediaPlayer(player: MediaPlayer) {
        if (mediaPlayer !== player) return

        mediaPlayer = null
        mediaPlayerPrepared = false
        mediaPlayerStartPending = false
        player.setOnPreparedListener(null)
        player.setOnErrorListener(null)
        player.release()
    }
}
