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

package org.connectbot.ctap2.android

import com.yubico.yubikit.core.YubiKeyDevice
import com.yubico.yubikit.core.fido.FidoConnection
import com.yubico.yubikit.core.smartcard.SmartCardConnection
import kotlinx.coroutines.suspendCancellableCoroutine
import org.connectbot.ctap2.Ctap2Client
import org.connectbot.ctap2.Ctap2Errors
import org.connectbot.ctap2.Fido2Credential
import org.connectbot.ctap2.Fido2Result
import org.connectbot.ctap2.YubiKitCtap2Client
import java.io.Closeable
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Opens CTAP2 sessions on an Android-discovered device. Use through [Ctap2DeviceWorker]. */
class Ctap2Device internal constructor(private val device: YubiKeyDevice) {
    /**
     * Open on the device worker. The caller owns the session across PIN entry.
     * YubiKit closes requestConnection's borrowed connection when the callback returns.
     */
    fun openUsbSession(): Ctap2Client {
        val connection = try {
            device.openConnection(FidoConnection::class.java)
        } catch (error: IOException) {
            // YubiKit 3.3.0 exposes a failed HID report descriptor read only by message.
            // It releases the interface and closes the failed connection before throwing.
            if (error.message != "Failed to read report descriptor") throw error
            device.openConnection(FidoConnection::class.java)
        }
        return YubiKitCtap2Client.open(connection)
    }

    /** Executes and closes the transient NFC session before its SDK callback returns. */
    suspend fun <T> withNfcSession(operation: (Ctap2Client) -> T): T = suspendCancellableCoroutine { continuation ->
        try {
            device.requestConnection(SmartCardConnection::class.java) { result ->
                try {
                    val value = YubiKitCtap2Client.open(result.value).use(operation)
                    continuation.resume(value)
                } catch (e: Exception) {
                    continuation.resumeWithException(e)
                }
            }
        } catch (e: Exception) {
            continuation.resumeWithException(e)
        }
    }

    /** Retains the active USB connection across PIN entry and retries. */
    inner class UsbImportSession : Closeable {
        private var client: Ctap2Client? = openUsbSession()

        fun enumerateCredentials(pin: String, rpFilter: (String) -> Boolean): Fido2Result<List<Fido2Credential>> {
            val result = client?.enumerateCredentials(pin, rpFilter)
            if (result != null) {
                val message = (result as? Fido2Result.Error)?.cause?.message.orEmpty()
                val stale = listOf("Failed to send full packet", "broken pipe", "connection reset")
                    .any { message.contains(it, ignoreCase = true) }
                if (!stale) return result
            }

            // Release the USB interface before YubiKit claims it again.
            close()
            return try {
                val replacement = openUsbSession()
                client = replacement
                replacement.enumerateCredentials(pin, rpFilter, retryWithPinProtocolV1 = true)
            } catch (error: Exception) {
                Ctap2Errors.fromException(error, "USB operation failed")
            }
        }

        override fun close() {
            client?.close()
            client = null
        }
    }

    val nfcTag: android.nfc.Tag?
        get() = (device as? com.yubico.yubikit.android.transport.nfc.NfcYubiKeyDevice)?.tag

    companion object {
        fun fromNfcTag(tag: android.nfc.Tag, executor: java.util.concurrent.ExecutorService): Ctap2Device = Ctap2Device(com.yubico.yubikit.android.transport.nfc.NfcYubiKeyDevice(tag, 30000, executor))
    }
}
