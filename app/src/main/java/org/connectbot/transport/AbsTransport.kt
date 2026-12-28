/*
 * ConnectBot: simple, powerful, open-source SSH client for Android
 * Copyright 2007-2026 Kenny Root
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

package org.connectbot.transport

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.ReceiveChannel
import org.connectbot.data.entity.Host
import org.connectbot.data.entity.HostCryptoConfig
import org.connectbot.data.entity.PortForward
import org.connectbot.di.CoroutineDispatchers
import org.connectbot.service.TerminalBridge
import org.connectbot.service.TerminalManager
import org.connectbot.sshlib.ConnectionInfo
import java.io.IOException

/**
 * Connection and stream operations are called on the injected IO dispatcher.
 *
 * @author Kenny Root
 */
abstract class AbsTransport {
    data class LegacyMismatch(val target: Host, val suggestion: HostCryptoConfig?)

    @Volatile
    var legacyMismatch: LegacyMismatch? = null
        protected set

    @JvmField
    var host: Host? = null

    @JvmField
    var bridge: TerminalBridge? = null

    @JvmField
    var manager: TerminalManager? = null

    private var _emulation: String? = null

    constructor()

    constructor(host: Host?, bridge: TerminalBridge?, manager: TerminalManager?) {
        this.host = host
        this.bridge = bridge
        this.manager = manager
    }

    /**
     * Causes transport to connect to the target host. After connecting but before a
     * session is started, must call back to [TerminalBridge.onConnected].
     * After that call a session may be opened.
     */
    abstract suspend fun connect(scope: CoroutineScope, dispatchers: CoroutineDispatchers, encoding: String)

    /** Separate SSH streams retain independent character decoders in the relay. */
    open val supportsZmodem: Boolean = false

    open suspend fun writeTransfer(buffer: ByteArray) = write(buffer)

    /** Abort is ASCII control data and remains legal if Telnet BINARY was refused or revoked. */
    open suspend fun writeTransferAbort(buffer: ByteArray) = writeTransfer(buffer)

    open suspend fun prepareTransfer() = Unit

    open fun verifyTransfer() = Unit

    open fun getOutputStreams(): List<ReceiveChannel<ByteArray>>? = null

    open suspend fun onOutputComplete() = Unit

    open fun onOutputFailure(cause: Exception) = Unit

    /** Write UTF-8 emulator input, applying any transport-specific encoding or input discipline. */
    open suspend fun writeKeyboardInput(buffer: ByteArray) = write(buffer)

    /** Handle unsuccessful connection setup. */
    open fun onConnectionFailure(error: Exception) = Unit

    open fun onReadFailure(error: IOException) = Unit

    /** Called after the relay flushes its decoder at drained EOF. */
    open fun onReadEof() = Unit

    /** Optional resource for a recoverable operation rejection, displayed by the console. */
    open fun userMessageForError(error: IOException): Int? = null

    open suspend fun carriageReturn() = write(byteArrayOf(13))

    /**
     * Reads byte-oriented transport input. Transports with ordered events or separate
     * output streams may leave this unsupported; their relay uses the corresponding input API.
     * Byte transports must support reading into the byte array
     * `buffer` at the start of `offset` and a maximum of
     * `length` bytes. If the remote host disconnects, throw an
     * [IOException].
     * @param buffer byte buffer to store read bytes into
     * @param offset where to start writing in the buffer
     * @param length maximum number of bytes to read
     * @return number of bytes read, or -1 after all input is drained
     * @throws IOException when remote host disconnects
     * @throws UnsupportedOperationException when the transport uses an event or stream API
     */
    @Throws(IOException::class)
    open suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int = throw UnsupportedOperationException("Transport does not expose byte reads")

    /**
     * Writes to the transport. If the host is not yet connected, simply return without
     * doing anything. An [IOException] should be thrown if there is an error after
     * connection.
     * @param buffer bytes to write to transport
     * @throws IOException when there is a problem writing after connection
     */
    @Throws(IOException::class)
    abstract suspend fun write(buffer: ByteArray)

    /**
     * Flushes the write commands to the transport.
     * @throws IOException when there is a problem writing after connection
     */
    @Throws(IOException::class)
    abstract suspend fun flush()

    /**
     * Release the connection and any resources allocated during setup.
     * Safe to call before connecting or after closing.
     */
    abstract suspend fun close()

    /** Cache character and pixel dimensions for connection setup without performing I/O. */
    open fun setInitialDimensions(columns: Int, rows: Int, width: Int, height: Int) = Unit

    /**
     * Tells the transport what dimensions the display is currently
     * @param columns columns of text
     * @param rows rows of text
     * @param width width in pixels
     * @param height height in pixels
     */
    abstract suspend fun resize(columns: Int, rows: Int, width: Int, height: Int)

    open fun setOptions(options: Map<String, String>) {
        // do nothing
    }

    open fun getOptions(): Map<String, String>? = null

    open fun setCompression(compression: Boolean) {
        // do nothing
    }

    open fun setUseAuthAgent(useAuthAgent: String) {
        // do nothing
    }

    open fun setEmulation(emulation: String?) {
        this._emulation = emulation
    }

    open fun getEmulation(): String? = _emulation

    open fun setHost(host: Host?) {
        this.host = host
    }

    open fun setBridge(bridge: TerminalBridge?) {
        this.bridge = bridge
    }

    open fun setManager(manager: TerminalManager?) {
        this.manager = manager
    }

    /**
     * Whether or not this transport type can forward ports.
     * @return true on ability to forward ports
     */
    open fun canForwardPorts(): Boolean = false

    /**
     * Adds the [PortForward] to the list.
     * @param portForward the port forward bean to add
     * @return true on successful addition
     */
    open fun addPortForward(portForward: PortForward): Boolean = false

    /**
     * Enables a port forward member. After calling this method, the port forward should
     * be operational iff it could be enabled by the transport.
     * @param portForward member of our current port forwards list to enable
     * @return true on successful port forward setup
     */
    open suspend fun enablePortForward(portForward: PortForward): Boolean = false

    /**
     * Disables a port forward member. After calling this method, the port forward should
     * be non-functioning iff it could be disabled by the transport.
     * @param portForward member of our current port forwards list to disable
     * @return true on successful port forward tear-down
     */
    open suspend fun disablePortForward(portForward: PortForward): Boolean = false

    /**
     * Removes the [PortForward] from the available port forwards.
     * @param portForward the port forward bean to remove
     * @return true on successful removal
     */
    open suspend fun removePortForward(portForward: PortForward): Boolean = false

    /**
     * Gets a list of the [PortForward] currently used by this transport.
     * @return the list of port forwards
     */
    open fun getPortForwards(): List<PortForward>? = null

    abstract fun isConnected(): Boolean
    abstract fun isSessionOpen(): Boolean

    /**
     * @return int default port for protocol
     */
    abstract fun getDefaultPort(): Int

    /**
     * @param username
     * @param hostname
     * @param port
     * @return
     */
    abstract fun getDefaultNickname(username: String?, hostname: String?, port: Int): String

    /**
     * @param uri
     * @param selection
     */
    abstract fun getSelectionArgs(uri: Uri, selection: MutableMap<String, String>)

    /**
     * @param uri
     * @return
     */
    abstract fun createHost(uri: Uri): Host

    /**
     * @return
     */
    abstract fun usesNetwork(): Boolean

    /**
     * Gets the local IP address of the transport connection if available.
     * @return the local IP address or null
     */
    abstract fun getLocalIpAddress(): String?

    /** Negotiated SSH details, retained after disconnect or Mosh handoff. */
    open fun getSshConnectionInfo(): ConnectionInfo? = null

    open fun getSshHostFingerprints(): String? = null

    open fun getSshLastRekeyAtEpochMillis(): Long? = null

    open fun getSshPolicyDetails(): List<SshPolicyDetails> = emptyList()

    /**
     * Called when the application goes to background.
     * Used by Mosh to signal SIGSTOP to the mosh-client process.
     */
    open fun onBackground() {
        // Default: do nothing
    }

    /**
     * Called when the application returns to foreground.
     * Used by Mosh to signal SIGCONT to resume the mosh-client process.
     */
    open fun onForeground() {
        // Default: do nothing
    }

    /**
     * Called when the screen turns off.
     * Used by Mosh to pause the client when screen is off.
     */
    open fun onScreenOff() {
        // Default: do nothing
    }

    /**
     * Called when the screen turns on.
     * Used by Mosh to resume the client when screen is on.
     */
    open fun onScreenOn() {
        // Default: do nothing
    }

    /**
     * Whether this transport should reset (reconnect) on network connectivity changes.
     * SSH returns true, Mosh returns false (Mosh handles network roaming internally).
     */
    open fun resetOnConnectionChange(): Boolean = true
}
