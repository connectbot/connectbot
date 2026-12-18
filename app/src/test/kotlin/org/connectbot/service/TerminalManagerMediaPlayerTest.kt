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

import android.content.Context
import android.media.MediaPlayer
import org.connectbot.util.PreferenceConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class TerminalManagerMediaPlayerTest {
    private lateinit var manager: TerminalManager
    private val createdPlayers = mutableListOf<MediaPlayer>()

    @Before
    fun setUp() {
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(1000, -1) }
        ShadowMediaPlayer.setCreateListener { player, _ ->
            createdPlayers.add(player)
        }

        manager = TerminalManager()
        manager.res = RuntimeEnvironment.getApplication().resources
        manager.prefs = RuntimeEnvironment.getApplication().getSharedPreferences("media-player", Context.MODE_PRIVATE)
    }

    @Test
    fun mediaPlayerPreparesAsynchronously() {
        enableMediaPlayer()

        assertEquals(ShadowMediaPlayer.State.PREPARING, shadowOfPlayer(createdPlayers.single()).state)
    }

    @Test
    fun bellRequestedWhilePreparingStartsAfterPrepared() {
        enableMediaPlayer()
        val shadow = shadowOfPlayer(createdPlayers.single())

        manager.playBeep()
        assertEquals(ShadowMediaPlayer.State.PREPARING, shadow.state)

        shadow.invokePreparedListener()
        assertEquals(ShadowMediaPlayer.State.STARTED, shadow.state)
    }

    @Test
    fun stalePreparedCallbackDoesNotPrepareReplacementPlayer() {
        enableMediaPlayer()
        val oldPlayer = createdPlayers.single()
        val oldPreparedListener = shadowOfPlayer(oldPlayer).onPreparedListener
        disableMediaPlayer()

        enableMediaPlayer()
        val replacementShadow = shadowOfPlayer(createdPlayers[1])

        manager.playBeep()
        oldPreparedListener.onPrepared(oldPlayer)
        assertEquals(ShadowMediaPlayer.State.PREPARING, replacementShadow.state)

        replacementShadow.invokePreparedListener()
        assertEquals(ShadowMediaPlayer.State.STARTED, replacementShadow.state)
    }

    @Test
    fun mediaErrorReleasesPlayerAndDropsPendingStart() {
        enableMediaPlayer()
        val failingPlayer = createdPlayers.single()
        val failingShadow = shadowOfPlayer(failingPlayer)

        manager.playBeep()
        failingShadow.invokeErrorListener(1, 0)

        assertEquals(ShadowMediaPlayer.State.END, failingShadow.state)
        assertNull(currentMediaPlayer())

        manager.playBeep()
        assertNull(currentMediaPlayer())

        enableMediaPlayer()
        val replacementShadow = shadowOfPlayer(createdPlayers[1])
        replacementShadow.invokePreparedListener()
        assertEquals(ShadowMediaPlayer.State.PREPARED, replacementShadow.state)
    }

    @Test
    fun staleErrorCallbackDoesNotReleaseReplacementPlayer() {
        enableMediaPlayer()
        val oldPlayer = createdPlayers.single()
        val oldErrorListener = errorListenerOfPlayer(oldPlayer)
        disableMediaPlayer()

        enableMediaPlayer()
        val replacementPlayer = createdPlayers[1]
        val replacementShadow = shadowOfPlayer(replacementPlayer)

        assertTrue(oldErrorListener.onError(oldPlayer, 1, 0))
        assertSame(replacementPlayer, currentMediaPlayer())
        assertEquals(ShadowMediaPlayer.State.PREPARING, replacementShadow.state)
    }

    @Test
    fun setupFailureReleasesPlayer() {
        DataSource.setFileDescriptorTransform { _, _ -> "bell" }
        ShadowMediaPlayer.addException(DataSource.toDataSource("bell"), IOException("cannot read bell"))

        try {
            enableMediaPlayer()

            assertNull(currentMediaPlayer())
            assertEquals(ShadowMediaPlayer.State.END, shadowOfPlayer(createdPlayers.single()).state)
        } finally {
            DataSource.reset()
        }
    }

    @Test
    fun playbackFailureReleasesPlayer() {
        enableMediaPlayer()
        val shadow = shadowOfPlayer(createdPlayers.single())
        shadow.invokePreparedListener()
        shadow.setState(ShadowMediaPlayer.State.END)
        shadow.invalidStateBehavior = ShadowMediaPlayer.InvalidStateBehavior.EMULATE

        manager.playBeep()

        assertNull(currentMediaPlayer())
    }

    @Test
    fun enablingBellCreatesAtMostOnePlayer() {
        manager.bellMediaPlayer.setEnabled(false, manager.res, manager.prefs)
        assertTrue(createdPlayers.isEmpty())

        manager.bellMediaPlayer.setEnabled(true, manager.res, manager.prefs)
        assertTrue(manager.bellMediaPlayer.isEnabled)
        assertEquals(1, createdPlayers.size)

        manager.bellMediaPlayer.setEnabled(true, manager.res, manager.prefs)
        assertEquals(1, createdPlayers.size)

        manager.bellMediaPlayer.setEnabled(false, manager.res, manager.prefs)
        assertFalse(manager.bellMediaPlayer.isEnabled)
    }

    @Test
    fun volumeUpdatesEnabledPlayerOnly() {
        assertFalse(manager.bellMediaPlayer.isEnabled)

        enableMediaPlayer()
        val shadow = shadowOfPlayer(createdPlayers.single())
        assertTrue(manager.bellMediaPlayer.isEnabled)

        manager.prefs.edit().putFloat(PreferenceConstants.BELL_VOLUME, 0.4f).apply()
        manager.bellMediaPlayer.updateVolume(manager.prefs)
        assertEquals(0.4f, shadow.leftVolume, 0.001f)
        assertEquals(0.4f, shadow.rightVolume, 0.001f)

        disableMediaPlayer()
        assertFalse(manager.bellMediaPlayer.isEnabled)
        manager.bellMediaPlayer.updateVolume(manager.prefs)
    }

    private fun shadowOfPlayer(player: MediaPlayer): ShadowMediaPlayer = Shadow.extract(player)

    private fun errorListenerOfPlayer(player: MediaPlayer): MediaPlayer.OnErrorListener {
        val field = ShadowMediaPlayer::class.java.getDeclaredField("errorListener")
        field.isAccessible = true
        return field.get(shadowOfPlayer(player)) as MediaPlayer.OnErrorListener
    }

    private fun currentMediaPlayer(): MediaPlayer? {
        val field = BellMediaPlayer::class.java.getDeclaredField("mediaPlayer")
        field.isAccessible = true
        return field.get(manager.bellMediaPlayer) as MediaPlayer?
    }

    private fun enableMediaPlayer() {
        manager.bellMediaPlayer.enable(manager.res, manager.prefs)
    }

    private fun disableMediaPlayer() {
        manager.bellMediaPlayer.disable()
    }
}
