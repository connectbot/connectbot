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

import android.content.Context
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.security.ProviderInstaller
import com.google.android.gms.security.ProviderInstaller.ProviderInstallListener
import org.junit.Test
import org.mockito.Mockito.mockStatic
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions

class ProviderLoaderTest {
    @Test
    fun outdatedPlayServicesReportsStatusAndCode() {
        val context = mock<Context>()
        val listener = mock<ProviderLoaderListener>()
        mockStatic(ProviderInstaller::class.java).use { installer ->
            ProviderLoader.load(context, listener)
            val callback = argumentCaptor<ProviderInstallListener>()
            installer.verify { ProviderInstaller.installIfNeededAsync(eq(context), callback.capture()) }
            callback.firstValue.onProviderInstallFailed(ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED, null)
        }

        verify(listener).onProviderLoaderError("Google Play services SERVICE_VERSION_UPDATE_REQUIRED (2)")
        verifyNoMoreInteractions(listener)
    }
}
