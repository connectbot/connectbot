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

package org.connectbot.util

import org.conscrypt.OpenSSLProvider
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import java.security.Security

class ProviderLoaderTest {
    @Test
    fun duplicateConscryptReportsWhyInstallationFailed() {
        val provider = OpenSSLProvider()
        val added = Security.addProvider(provider) != -1
        try {
            val listener = mock<ProviderLoaderListener>()
            ProviderLoader.load(mock(), listener)

            verify(listener).onProviderLoaderError("A provider with the same name is already installed")
            verifyNoMoreInteractions(listener)
        } finally {
            if (added) Security.removeProvider(provider.name)
        }
    }
}
