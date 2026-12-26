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

package org.connectbot.fido2

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import com.yubico.yubikit.android.transport.usb.UsbYubiKeyDevice
import com.yubico.yubikit.android.transport.usb.UsbYubiKeyManager
import com.yubico.yubikit.core.fido.FidoConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Answers
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import com.yubico.yubikit.core.util.Result as DeviceResult

/** Exercise YubiKit's USB setup before CTAP initialization or any PIN prompt (#2806). */
@RunWith(RobolectricTestRunner::class)
class Token2UsbDescriptorTest {
    @Test
    fun compositeDeviceOpensWithDeclaredReportLength() {
        val token = Token2UsbDevice(rejectOversized = true)
        token.openAndClose()
        token.verifyTransfers(34)
    }

    @Test
    fun failedLengthLookupAllowsShortReportResponse() {
        val token = Token2UsbDevice(hidBytesRead = -1)
        token.openAndClose()
        token.verifyTransfers(256)
    }

    @Test
    fun failedLengthLookupAndRejectedOversizedRequestReproduceIssue2806() {
        val token = Token2UsbDevice(hidBytesRead = -1, rejectOversized = true)
        token.verifyReportFailure(256)
    }

    @Test
    fun callbackApiAlsoFailsBeforeDeliveringAConnection() {
        val token = Token2UsbDevice(hidBytesRead = -1, rejectOversized = true)
        token.sdkDevice().use { device ->
            val result = CompletableFuture<DeviceResult<FidoConnection, IOException>>()
            device.requestConnection(FidoConnection::class.java) { result.complete(it) }
            val response = result.get(5, TimeUnit.SECONDS)
            val failure = assertThrows(IOException::class.java) { response.value }
            assertEquals("Failed to read report descriptor", failure.message)
        }
        token.verifyTransfers(256)
    }

    @Test
    fun shortHidDescriptorAlsoTriggersOversizedRequest() {
        val token = Token2UsbDevice(hidBytesRead = 8, rejectOversized = true)
        token.verifyReportFailure(256)
    }

    @Test
    fun failedReportReadAtDeclaredLengthProducesSameError() {
        val token = Token2UsbDevice(reportFailures = 1)
        token.verifyReportFailure(34)
    }
}

internal class Token2UsbDevice(
    private val hidBytesRead: Int = 9,
    private val rejectOversized: Boolean = false,
    private var reportFailures: Int = 0,
) {
    // The issue supplies the length and endpoints. The report bytes are a synthetic
    // FIDO usage page with one 64-byte input and one 64-byte output report.
    private val report = "06d0f10901a1010920150026ff007508954081020921150026ff00750895409102c0".hexToByteArray()
    private val hidDescriptor = byteArrayOf(9, 0x21, 0x10, 1, 0, 1, 0x22, report.size.toByte(), 0)
    private val requests = mutableListOf<Pair<Int, Int>>()
    private val hid = usbInterface(
        0,
        UsbConstants.USB_CLASS_HID,
        endpoint(0x83, UsbConstants.USB_ENDPOINT_XFER_INT, 64),
        endpoint(0x04, UsbConstants.USB_ENDPOINT_XFER_INT, 64),
    )
    private val ccid = usbInterface(
        1,
        UsbConstants.USB_CLASS_CSCID,
        endpoint(0x06, UsbConstants.USB_ENDPOINT_XFER_BULK, 64),
        endpoint(0x85, UsbConstants.USB_ENDPOINT_XFER_BULK, 64),
        endpoint(0x87, UsbConstants.USB_ENDPOINT_XFER_INT, 8),
    )
    private val device = mock(UsbDevice::class.java).apply {
        `when`(vendorId).thenReturn(0x349e)
        `when`(productId).thenReturn(0x0024)
        `when`(interfaceCount).thenReturn(2)
        `when`(getInterface(0)).thenReturn(hid)
        `when`(getInterface(1)).thenReturn(ccid)
    }
    private val connections = mutableListOf<UsbDeviceConnection>()

    private fun newConnection() = mock(UsbDeviceConnection::class.java) { call ->
        when (call.method.name) {
            "claimInterface" -> true

            "controlTransfer" -> {
                assertEquals(0x81, call.getArgument<Int>(0)) // IN, standard, interface
                assertEquals(6, call.getArgument<Int>(1)) // GET_DESCRIPTOR
                assertEquals(0, call.getArgument<Int>(3)) // HID interface
                readDescriptor(call.getArgument(2), call.getArgument(4), call.getArgument(5))
            }

            else -> Answers.RETURNS_DEFAULTS.answer(call)
        }
    }

    private val manager = mock(UsbManager::class.java).apply {
        `when`(hasPermission(device)).thenReturn(true)
        `when`(openDevice(device)).thenAnswer { newConnection().also(connections::add) }
    }

    private fun readDescriptor(value: Int, buffer: ByteArray, length: Int): Int {
        requests.add(value to length)
        val bytes = when (value) {
            0x2100 -> {
                if (hidBytesRead < 0) return -1
                hidDescriptor.copyOf(hidBytesRead)
            }

            0x2200 -> {
                if (reportFailures > 0) {
                    reportFailures--
                    return -1
                }
                if (rejectOversized && length > report.size) return -1
                report
            }

            else -> error("Unexpected descriptor request $value")
        }
        val count = minOf(bytes.size, length)
        bytes.copyInto(buffer, endIndex = count)
        return count
    }

    fun sdkDevice(): UsbYubiKeyDevice {
        // Initialize the same connection handlers as YubiKit's USB discovery.
        UsbYubiKeyManager(RuntimeEnvironment.getApplication())
        return UsbYubiKeyDevice(manager, device)
    }

    fun openAndClose() {
        sdkDevice().use { it.openConnection(FidoConnection::class.java).close() }
    }

    fun verifyReportFailure(length: Int) {
        val failure = assertThrows(IOException::class.java) { openAndClose() }
        assertEquals("Failed to read report descriptor", failure.message)
        verifyTransfers(length)
    }

    fun verifyTransfers(vararg lengths: Int) {
        assertEquals(lengths.flatMap { listOf(0x2100 to 9, 0x2200 to it) }, requests)
        assertEquals(lengths.size, connections.size)
        for (connection in connections) {
            verify(connection).claimInterface(hid, true)
            verify(connection, never()).claimInterface(ccid, true)
            verify(connection).releaseInterface(hid)
            verify(connection).close()
        }
    }

    private fun endpoint(address: Int, transferType: Int, packetSize: Int) = mock(UsbEndpoint::class.java).apply {
        `when`(getAddress()).thenReturn(address)
        `when`(direction).thenReturn(address and UsbConstants.USB_DIR_IN)
        `when`(type).thenReturn(transferType)
        `when`(maxPacketSize).thenReturn(packetSize)
    }

    private fun usbInterface(id: Int, type: Int, vararg endpoints: UsbEndpoint) = mock(UsbInterface::class.java).apply {
        `when`(getId()).thenReturn(id)
        `when`(interfaceClass).thenReturn(type)
        `when`(endpointCount).thenReturn(endpoints.size)
        endpoints.forEachIndexed { index, endpoint -> `when`(getEndpoint(index)).thenReturn(endpoint) }
    }
}
