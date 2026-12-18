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
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowMediaPlayer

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

    private fun shadowOfPlayer(player: MediaPlayer): ShadowMediaPlayer = Shadow.extract(player)

    private fun enableMediaPlayer() {
        val method = TerminalManager::class.java.getDeclaredMethod("enableMediaPlayer")
        method.isAccessible = true
        method.invoke(manager)
    }

    private fun disableMediaPlayer() {
        val method = TerminalManager::class.java.getDeclaredMethod("disableMediaPlayer")
        method.isAccessible = true
        method.invoke(manager)
    }
}
