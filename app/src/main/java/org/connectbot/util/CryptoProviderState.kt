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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.connectbot.di.CoroutineDispatchers
import org.connectbot.sshlib.SshKeys
import timber.log.Timber

/** One provider installation per application process, shared by host editing and connections. */
object CryptoProviderState {
    private var installation: CompletableDeferred<Unit>? = null

    suspend fun ensureLoaded(context: Context, dispatchers: CoroutineDispatchers) {
        val (completion, start) = synchronized(this) {
            installation?.let { it to false } ?: CompletableDeferred<Unit>().also { installation = it }.let { it to true }
        }
        if (start) {
            withContext(NonCancellable + dispatchers.default) {
                try {
                    loadPlatformProvider(context, dispatchers)
                    SshKeys.ensureEd25519Support()
                } catch (e: Exception) {
                    Timber.w(e, "Could not enable software Ed25519 support")
                } finally {
                    completion.complete(Unit)
                }
            }
        }
        completion.await()
    }

    private suspend fun loadPlatformProvider(context: Context, dispatchers: CoroutineDispatchers) {
        val loaded = CompletableDeferred<Unit>()
        try {
            withContext(dispatchers.main) {
                ProviderLoader.load(
                    context.applicationContext,
                    object : ProviderLoaderListener {
                        override fun onProviderLoaderSuccess() {
                            loaded.complete(Unit)
                        }

                        override fun onProviderLoaderError(reason: String) {
                            Timber.w("Conscrypt installation failed (%s); using installed providers", reason)
                            loaded.complete(Unit)
                        }
                    },
                )
            }
            loaded.await()
        } catch (e: Exception) {
            Timber.w(e, "Conscrypt installation failed; using installed providers")
        } catch (e: LinkageError) {
            Timber.w(e, "Conscrypt initialization failed; using installed providers")
        }
    }
}
