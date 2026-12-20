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

package org.connectbot.ui

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.connectbot.data.keyboard.VolumeButton
import org.connectbot.data.keyboard.VolumeKeyAction
import org.connectbot.data.migration.DatabaseMigrator
import org.connectbot.di.CoroutineDispatchers
import org.connectbot.util.NotificationPermissionHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AppViewModelVolumeMigrationTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var prefs: SharedPreferences
    private lateinit var migrator: DatabaseMigrator
    private lateinit var permission: NotificationPermissionHelper

    @Before
    fun setUp() = runTest(dispatcher) {
        Dispatchers.setMain(dispatcher)
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("volume-migration", Context.MODE_PRIVATE)
        migrator = mock(DatabaseMigrator::class.java)
        `when`(migrator.isMigrationNeeded()).thenReturn(false)
        permission = mock(NotificationPermissionHelper::class.java)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = AppViewModel(migrator, prefs, CoroutineDispatchers(dispatcher, dispatcher, dispatcher), permission)

    @Test
    fun migratesOptOutOnceEvenWhenDatabaseIsCurrent() = runTest(dispatcher) {
        val custom = VolumeKeyAction.Key("tab", listOf("shift")).encode()
        prefs.edit().putBoolean("volumefont", false).putString(VolumeButton.DOWN.preferenceKey, custom).apply()
        viewModel()
        advanceUntilIdle()

        assertFalse(prefs.contains("volumefont"))
        assertEquals(VolumeKeyAction.Preset.SYSTEM_VOLUME.encode(), prefs.getString(VolumeButton.UP.preferenceKey, null))
        assertEquals(custom, prefs.getString(VolumeButton.DOWN.preferenceKey, null))

        prefs.edit().remove(VolumeButton.UP.preferenceKey).apply()
        viewModel()
        advanceUntilIdle()
        assertFalse(prefs.contains(VolumeButton.UP.preferenceKey))
        assertEquals(custom, prefs.getString(VolumeButton.DOWN.preferenceKey, null))
    }

    @Test
    fun removesLegacyDefaultWithoutWritingButtonAssignments() = runTest(dispatcher) {
        prefs.edit().putBoolean("volumefont", true).apply()
        viewModel()
        advanceUntilIdle()

        assertFalse(prefs.contains("volumefont"))
        for (button in VolumeButton.entries) {
            assertFalse(prefs.contains(button.preferenceKey))
        }
    }
}
