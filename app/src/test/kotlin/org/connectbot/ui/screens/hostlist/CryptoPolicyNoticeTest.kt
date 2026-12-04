/*
 * ConnectBot: simple, powerful, open-source SSH client for Android
 * Copyright 2025-2026 Kenny Root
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

package org.connectbot.ui.screens.hostlist

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.connectbot.data.HostRepository
import org.connectbot.data.entity.Host
import org.connectbot.data.entity.HostCryptoConfig
import org.connectbot.di.CoroutineDispatchers
import org.connectbot.sshlib.AlgorithmCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CryptoPolicyNoticeTest {
    private val kex = AlgorithmCategory.KEX

    @Test
    fun directUpgradeOffersReviewUntilDismissed() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("policy-notice-test", Context.MODE_PRIVATE)
        val host = Host(nickname = "old", crypto = HostCryptoConfig(preset = "CUSTOM", kex = "curve25519-sha256"))
        val repository = mock(HostRepository::class.java)
        `when`(repository.observeHosts()).thenReturn(flowOf(listOf(host)))
        `when`(repository.getHosts()).thenReturn(listOf(host))
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = CoroutineDispatchers(dispatcher, dispatcher, dispatcher)
        fun viewModel() = HostListViewModel(context, repository, dispatchers, prefs)

        val originalKex = "curve25519-sha256"
        val alias = "curve25519-sha256@libssh.org"
        val defaults = mapOf(kex to listOf(originalKex, alias))
        val first = viewModel()
        first.updateCryptoPolicyNotice(defaults)
        val excluded = first.cryptoPolicyNotice.value!!.exclusions.single()
        assertEquals(host, excluded.host)
        assertEquals(listOf(alias), excluded.algorithms.getValue(kex))

        first.reviewCryptoPolicy()
        val reopened = viewModel()
        reopened.updateCryptoPolicyNotice(defaults)
        assertEquals(excluded, reopened.cryptoPolicyNotice.value!!.exclusions.single())
        reopened.dismissCryptoPolicyNotice()
        val afterDismissal = viewModel()
        afterDismissal.updateCryptoPolicyNotice(defaults)
        assertNull(afterDismissal.cryptoPolicyNotice.value)

        // A provider update or preset change can make an already implemented algorithm usable.
        val promoted = "mlkem768-sha256"
        val expanded = mapOf(kex to listOf(originalKex, alias, promoted))
        afterDismissal.updateCryptoPolicyNotice(expanded)
        assertEquals(listOf(promoted), afterDismissal.cryptoPolicyNotice.value!!.exclusions.single().algorithms[kex])
    }

    @Test
    fun previouslyUnavailableOrOptInAlgorithmsAreNewWhenDefaultCanUseThem() {
        val oldDefaults = mapOf(kex to listOf("existing"))
        val current = mapOf(kex to listOf("existing", "provider-change", "promoted", "new-allowed"))
        val added = defaultAlgorithmIds(current) - defaultAlgorithmIds(oldDefaults)
        val custom = mapOf(kex to listOf("new-allowed"))

        assertEquals(mapOf(kex to listOf("provider-change", "promoted")), newlyExcludedAlgorithms(added, current, custom))
        assertEquals(emptyMap<AlgorithmCategory, List<String>>(), newlyExcludedAlgorithms(added, current, current))
    }
}
