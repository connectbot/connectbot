/*
 * ConnectBot: simple, powerful, open-source SSH client for Android
 * Copyright 2012-2026 Kenny Root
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
import android.os.Process
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.connectbot.R
import org.connectbot.data.entity.Host
import org.connectbot.di.CoroutineDispatchers
import org.connectbot.service.DisconnectReason
import org.connectbot.service.TerminalBridge
import org.connectbot.service.TerminalManager
import org.connectbot.sshlib.SessionExit
import org.connectbot.util.HostConstants
import org.connectbot.util.InstallMosh
import org.mosh.MoshClient
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.util.Locale
import java.util.regex.Pattern

/**
 * Mosh transport implementation for ConnectBot.
 *
 * Mosh (Mobile Shell) provides a more robust connection than SSH for mobile devices.
 * It uses SSH for initial authentication and then switches to a UDP-based protocol
 * that handles roaming and intermittent connectivity gracefully.
 *
 * The connection flow is:
 * 1. Establish SSH connection to target host
 * 2. Run mosh-server on remote host via SSH
 * 3. Parse MOSH CONNECT response to get UDP port and key
 * 4. Close SSH connection
 * 5. Fork the installed mosh-client executable to connect via UDP
 *
 * @author Daniel Drown (original transport layer)
 * @author bqv (Tony O) - ConnectBot integration
 */
class Mosh : SSH {

    private var moshClientFd: FileDescriptor? = null
    private val moshPtyWindow = MoshPtyWindow { fd, size ->
        MoshClient.setPtyWindowSize(fd, size.rows, size.columns, size.width, size.height)
    }
    private val moshProcess = MoshProcess { pid, signal -> MoshClient.kill(pid, signal) }

    private var moshInputStream: FileInputStream? = null
    private var moshOutputStream: FileOutputStream? = null

    @Volatile
    private var moshConnected = false

    @Volatile
    private var initialSshDetached = false

    constructor() : super()

    constructor(host: Host?, bridge: TerminalBridge?, manager: TerminalManager?) : super(host, bridge, manager)

    override fun instanceProtocolName(): String = PROTOCOL

    override fun canForwardPorts(): Boolean = false

    override suspend fun finishConnection() {
        authenticated = true
    }

    override suspend fun connect(scope: CoroutineScope, dispatchers: CoroutineDispatchers, encoding: String) {
        val currentHost = host ?: return
        val terminalManager = manager ?: return

        if (!InstallMosh.isInstalled(terminalManager)) {
            bridge?.outputLine(manager?.res?.getString(R.string.terminal_mosh_installing))
        }

        InstallMosh.startInstall(terminalManager)

        // Wait for mosh installation to complete
        if (!InstallMosh.waitForInstall(60_000)) {
            bridge?.outputLine(manager?.res?.getString(R.string.terminal_mosh_install_timeout))
            Timber.w("Mosh installation timeout")
            return
        }

        bridge?.outputLine(manager?.res?.getString(R.string.terminal_mosh_starting))

        // First, establish SSH connection
        super.connect(scope, dispatchers, encoding)

        // Check if SSH authentication succeeded
        if (!authenticated) {
            Timber.d("SSH authentication failed, cannot start mosh")
            return
        }

        // Now launch mosh-server via SSH and get connection credentials
        try {
            val moshCredentials = launchMoshServer(currentHost)
            if (moshCredentials == null) {
                bridge?.outputLine(manager?.res?.getString(R.string.terminal_mosh_server_failed))
                close()
                bridge?.dispatchDisconnect(DisconnectReason.IO_ERROR)
                return
            }

            // The SSH leg is only a launcher for mosh-server. Once the server
            // has emitted credentials, detach it so later TCP loss does not
            // tear down the roaming UDP session.
            detachInitialSsh()

            // Start native mosh-client
            if (!startMoshClient(moshCredentials, currentHost)) {
                bridge?.outputLine(manager?.res?.getString(R.string.terminal_mosh_client_failed))
                close()
                bridge?.dispatchDisconnect(DisconnectReason.IO_ERROR)
                return
            }

            moshConnected = true
            bridge?.outputLine(manager?.res?.getString(R.string.terminal_mosh_connected))
            bridge?.onConnected()
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Timber.e(e, "Failed to establish mosh connection")
            bridge?.outputLine(manager?.res?.getString(R.string.terminal_mosh_error, e.message ?: "Unknown error"))
            close()
            bridge?.dispatchDisconnect(DisconnectReason.IO_ERROR)
        }
    }

    /**
     * Launch mosh-server on the remote host via SSH and parse the connection credentials.
     *
     * @param currentHost The host configuration
     * @return MoshCredentials containing IP, port, and key, or null on failure
     */
    internal suspend fun launchMoshServer(currentHost: Host): MoshCredentials? {
        try {
            val moshServerCmd = buildMoshServerCommand(currentHost)
            bridge?.outputLine(manager?.res?.getString(R.string.terminal_mosh_launching_server))
            Timber.d("Launching mosh-server: $moshServerCmd")

            // Open a session and execute mosh-server
            val moshSession = client?.openSession() ?: return null

            // Wait for mosh-server to output connection info.
            val stdout = ByteArrayOutputStream()
            val stderr = ByteArrayOutputStream()
            val protocol = BootstrapProtocol()
            var exit: SessionExit? = null
            try {
                if (!moshSession.requestExec(moshServerCmd)) {
                    Timber.e("Server rejected mosh-server exec request")
                    return null
                }
                withTimeoutOrNull(5_000L) {
                    coroutineScope {
                        val stderrReader = launch(start = CoroutineStart.UNDISPATCHED) {
                            for (data in moshSession.stderr) stderr.retainDiagnostic(data)
                        }
                        while (true) {
                            val data = moshSession.read() ?: break
                            stdout.retainDiagnostic(data)
                            protocol.read(data)
                            if (protocol.connect != null) {
                                break
                            }
                        }
                        if (protocol.connect != null) {
                            stderrReader.cancel()
                        } else {
                            exit = moshSession.exitInfo.await()
                        }
                    }
                }
                if (protocol.connect == null && exit == null && moshSession.exitInfo.isCompleted) {
                    exit = moshSession.exitInfo.await()
                }
            } finally {
                moshSession.close()
                currentCoroutineContext().ensureActive()
                if (protocol.connect == null) outputMoshDiagnostics(stdout)
                outputMoshDiagnostics(stderr)
                (exit as? SessionExit.Status)?.let {
                    bridge?.outputLine(manager?.res?.getString(R.string.terminal_mosh_server_exit_code, it.code))
                }
            }

            val connect = protocol.connect ?: return null
            val explicitIp = protocol.explicitIp
            val sshConnectionIp = protocol.sshConnectionIp
            val clientIp = chooseMoshClientIp(currentHost, explicitIp, sshConnectionIp)
            if (clientIp == null) {
                Timber.e("Failed to determine mosh client IP from host ${currentHost.hostname}")
                return null
            }
            Timber.d(
                "Using mosh client IP: $clientIp (explicitIp=$explicitIp, sshConnectionIp=$sshConnectionIp)",
            )

            return MoshCredentials(
                ip = clientIp,
                port = connect.first,
                key = connect.second,
            )
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Timber.e(e, "Error launching mosh-server")
            return null
        }
    }

    private fun ByteArrayOutputStream.retainDiagnostic(data: ByteArray) {
        write(data, 0, minOf(data.size, MAX_DIAGNOSTIC_BYTES - size()))
    }

    private fun outputMoshDiagnostics(output: ByteArrayOutputStream) {
        val text = output.toString(Charsets.UTF_8.name()).lineSequence()
            .filterNot { line -> MOSH_PROTOCOL_PREFIXES.any { line == it || line.startsWith("$it ") } }
            .map { line ->
                buildString {
                    for (ch in line) {
                        append(if (ch.isISOControl() || ch.category == CharCategory.FORMAT) '\uFFFD' else ch)
                    }
                }
            }
            .joinToString("\n")
            .trimEnd('\r', '\n')
        if (text.isNotBlank()) bridge?.outputLine(text)
    }

    private fun quoteShellWord(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    /**
     * Build the mosh-server command based on host configuration.
     */
    internal fun buildMoshServerCommand(currentHost: Host): String {
        val serverCmd = currentHost.moshServer?.takeIf { it.isNotBlank() } ?: "mosh-server"

        val portArg = if (currentHost.moshPort > 0) {
            " -p ${currentHost.moshPort}"
        } else {
            ""
        }

        val locale = currentHost.locale
        val localeEnvironment = if (locale.isBlank()) "" else "LANG=${quoteShellWord(locale)} LC_ALL=${quoteShellWord(locale)} "
        val localeFallback = if (locale.isBlank()) " -l LANG=en_US.UTF-8" else ""
        val networkTimeout = currentHost.moshNetworkTimeout?.also { require(it >= 0) }?.toString()
            ?: "\"\${MOSH_SERVER_NETWORK_TMOUT:-604800}\""

        // Ask for SSH_CONNECTION as a fallback. We do not pass mosh-server -s,
        // so the server keeps its default bind behavior instead of being pinned
        // to the SSH-facing interface.
        val script = "[ -n \"\$SSH_CONNECTION\" ] && printf \"\\nMOSH SSH_CONNECTION %s\\n\" \"\$SSH_CONNECTION\"; " +
            "exec env ${localeEnvironment}MOSH_SERVER_NETWORK_TMOUT=$networkTimeout $serverCmd new -c 256$portArg$localeFallback"
        return "sh -c ${quoteShellWord(script)}"
    }

    private class BootstrapProtocol {
        private val line = ByteArrayOutputStream()
        private var oversized = false
        var connect: Pair<String, String>? = null
            private set
        var explicitIp: String? = null
            private set
        var sshConnectionIp: String? = null
            private set

        fun read(data: ByteArray) {
            for (byte in data) {
                when {
                    byte == '\n'.code.toByte() -> {
                        if (!oversized) parse(line.toString(Charsets.UTF_8.name()).removeSuffix("\r"))
                        line.reset()
                        oversized = false
                    }

                    line.size() < MAX_PROTOCOL_LINE_BYTES -> line.write(byte.toInt())

                    else -> oversized = true
                }
            }
        }

        private fun parse(record: String) {
            val credentials = MOSH_CONNECT_PATTERN.matcher(record)
            val ip = MOSH_IP_PATTERN.matcher(record)
            val connection = MOSH_SSH_CONNECTION_PATTERN.matcher(record)
            when {
                connect == null && credentials.matches() -> {
                    val port = credentials.group(1) ?: return
                    val key = credentials.group(2) ?: return
                    connect = port to key
                }

                explicitIp == null && ip.matches() -> explicitIp = ip.group(1)

                sshConnectionIp == null && connection.matches() -> sshConnectionIp = connection.group(1)
            }
        }
    }

    private fun chooseMoshClientIp(currentHost: Host, explicitIp: String?, sshConnectionIp: String?): String? {
        explicitIp?.let { return it }

        // Reuse the peer that won cbssh's connection race, including a public
        // NAT endpoint. Resolving again can select a different server or family.
        client?.remoteAddress?.address?.hostAddress?.let { return it }

        // A jump channel has no direct TCP peer. Prefer the destination reported
        // by the remote SSH server instead of resolving its hostname locally.
        return sshConnectionIp ?: resolveHostAddress(currentHost)?.hostAddressForMosh()
    }

    private fun resolveHostAddress(currentHost: Host): InetAddress? {
        val hostname = currentHost.hostname.trim().trim('[', ']')
        if (hostname.isEmpty()) {
            return null
        }

        return try {
            val allAddresses = InetAddress.getAllByName(hostname).toList()
            val addresses = if (HostConstants.isIpAddress(hostname)) {
                allAddresses
            } else {
                when (currentHost.ipVersion) {
                    HostConstants.IPVERSION_IPV4_ONLY -> allAddresses.filterIsInstance<Inet4Address>()
                    HostConstants.IPVERSION_IPV6_ONLY -> allAddresses.filterIsInstance<Inet6Address>()
                    else -> allAddresses
                }
            }

            addresses.firstOrNull()
        } catch (e: Exception) {
            Timber.w(e, "Failed to resolve mosh host address: $hostname")
            null
        }
    }

    private fun InetAddress.hostAddressForMosh(): String? = hostAddress?.substringBefore('%')

    private suspend fun detachInitialSsh() {
        initialSshDetached = true
        super.close()
    }

    /**
     * Start the external mosh-client process.
     *
     * @param credentials The MOSH CONNECT credentials
     * @param currentHost The host configuration
     * @return true if mosh-client started successfully
     */
    private fun startMoshClient(credentials: MoshCredentials, currentHost: Host): Boolean {
        try {
            val terminfoPath = InstallMosh.getTerminfoPath()
            if (terminfoPath == null) {
                Timber.e("Mosh terminfo database is not installed")
                return false
            }

            val moshClientPath = manager?.let { InstallMosh.getMoshClientPath(it) }
            if (moshClientPath == null) {
                Timber.e("mosh-client native payload is not installed")
                return false
            }

            val locale = currentHost.locale.takeIf { it.isNotBlank() } ?: "en_US.UTF-8"
            val initialSize = moshPtyWindow.snapshot()

            val processIdArray = LongArray(1)
            moshClientFd = MoshClient.forkExec(
                moshClientPath,
                credentials.ip,
                credentials.port,
                credentials.key,
                terminfoPath,
                locale,
                initialSize.rows,
                initialSize.columns,
                initialSize.width,
                initialSize.height,
                processIdArray,
            )

            if (moshClientFd == null) {
                Timber.e("Failed to fork mosh-client")
                return false
            }

            val processId = processIdArray[0]
            moshProcess.attach(processId)
            moshPtyWindow.attach(moshClientFd!!)
            Timber.d("Mosh-client started with PID: $processId")

            // Set up I/O streams
            moshInputStream = FileInputStream(moshClientFd)
            moshOutputStream = FileOutputStream(moshClientFd)

            // Start exit watcher thread
            startExitWatcher(processId)

            return true
        } catch (e: Exception) {
            Timber.e(e, "Error starting mosh-client")
            return false
        }
    }

    /**
     * Start a thread to watch for mosh-client process exit.
     */
    private fun startExitWatcher(processId: Long) {
        Thread {
            val exitCode = MoshClient.waitFor(processId)
            moshProcess.exited(processId)
            Timber.d("Mosh-client exited with code: $exitCode")
            if (moshConnected) {
                bridge?.dispatchDisconnect(DisconnectReason.REMOTE_EOF)
            }
        }.apply {
            name = "MoshExitWatcher"
            isDaemon = true
            start()
        }
    }

    override suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val inputStream = moshInputStream ?: throw IOException("Mosh client not connected")

        val bytesRead = try {
            inputStream.read(buffer, offset, length)
        } catch (e: IOException) {
            bridge?.dispatchDisconnect(DisconnectReason.IO_ERROR)
            throw e
        }
        if (bytesRead < 0) {
            bridge?.dispatchDisconnect(DisconnectReason.REMOTE_EOF)
            throw IOException("Mosh client disconnected")
        }
        return bytesRead
    }

    override suspend fun write(buffer: ByteArray) {
        moshOutputStream?.write(buffer)
    }

    override suspend fun flush() {
        moshOutputStream?.flush()
    }

    override suspend fun close() {
        moshConnected = false
        initialSshDetached = false
        moshPtyWindow.detach()

        // Resume a suspended client before asking it to send the shutdown handshake.
        moshProcess.terminate()

        // Close mosh client streams
        try {
            moshOutputStream?.close()
        } catch (e: IOException) {
            Timber.d(e, "Error closing mosh output stream")
        }
        moshOutputStream = null

        try {
            moshInputStream?.close()
        } catch (e: IOException) {
            Timber.d(e, "Error closing mosh input stream")
        }
        moshInputStream = null

        moshClientFd = null

        // Close SSH connection
        super.close()
    }

    override fun isConnected(): Boolean = moshConnected || super.isConnected()

    override fun isSessionOpen(): Boolean = moshConnected

    override fun onDisconnect(reason: DisconnectReason) {
        if (initialSshDetached || moshConnected) {
            Timber.d("Ignoring initial SSH connection loss after mosh handoff")
            return
        }

        super.onDisconnect(reason)
    }

    override fun setInitialDimensions(columns: Int, rows: Int, width: Int, height: Int) {
        this.columns = columns
        this.rows = rows
        this.width = width
        this.height = height

        moshPtyWindow.setSize(columns, rows, width, height)
    }

    override suspend fun resize(columns: Int, rows: Int, width: Int, height: Int) {
        setInitialDimensions(columns, rows, width, height)

        try {
            moshPtyWindow.update(columns, rows, width, height)
        } catch (e: Exception) {
            Timber.e(e, "Failed to set mosh PTY window size")
        }
    }

    override fun getDefaultPort(): Int = DEFAULT_PORT

    override fun getDefaultNickname(username: String?, hostname: String?, port: Int): String = if (port == DEFAULT_PORT) {
        String.format(Locale.US, "mosh:%s@%s", username, hostname)
    } else {
        String.format(Locale.US, "mosh:%s@%s:%d", username, hostname, port)
    }

    override fun createHost(uri: Uri): Host {
        val hostname = uri.host
        val username = uri.userInfo
        var port = uri.port
        if (port < 0) {
            port = DEFAULT_PORT
        }
        val nickname = getDefaultNickname(username, hostname, port)

        return Host.createMoshHost(
            nickname = nickname,
            hostname = hostname ?: "",
            port = port,
            username = username ?: "",
        )
    }

    override fun getSelectionArgs(uri: Uri, selection: MutableMap<String, String>) {
        selection["protocol"] = PROTOCOL
        selection["nickname"] = uri.fragment ?: ""
        selection["hostname"] = uri.host ?: ""

        var port = uri.port
        if (port < 0) {
            port = DEFAULT_PORT
        }
        selection["port"] = port.toString()
        selection["username"] = uri.userInfo ?: ""
    }

    // Lifecycle methods for mosh-client process management

    override fun onBackground() {
        if (moshConnected) moshProcess.pause()
    }

    override fun onForeground() {
        if (moshConnected) moshProcess.resume()
    }

    override fun onScreenOff() {
        // Optionally pause mosh-client when screen is off to save battery
        onBackground()
    }

    override fun onScreenOn() {
        // Resume mosh-client when screen turns on
        onForeground()
    }

    /**
     * Mosh handles network roaming internally, so we don't need to reset on connection changes.
     */
    override fun resetOnConnectionChange(): Boolean = false

    /**
     * Mosh connection credentials parsed from MOSH CONNECT output.
     */
    internal data class MoshCredentials(
        val ip: String,
        val port: String,
        val key: String,
    )

    companion object {
        private const val PROTOCOL = "mosh"
        private const val DEFAULT_PORT = 22 // SSH port for initial connection

        private const val MAX_DIAGNOSTIC_BYTES = 8192
        private const val MAX_PROTOCOL_LINE_BYTES = 4096

        private val MOSH_PROTOCOL_PREFIXES = listOf("MOSH CONNECT", "MOSH IP", "MOSH SSH_CONNECTION")

        // Pattern to match MOSH CONNECT output
        // Format: MOSH CONNECT <port> <key>
        private val MOSH_CONNECT_PATTERN = Pattern.compile(
            "^MOSH CONNECT (\\d+) (\\S+)",
            Pattern.MULTILINE,
        )
        private val MOSH_IP_PATTERN = Pattern.compile(
            "^MOSH IP (\\S+)\\s*$",
            Pattern.MULTILINE,
        )
        private val MOSH_SSH_CONNECTION_PATTERN = Pattern.compile(
            "^MOSH SSH_CONNECTION \\S+ \\d+ (\\S+) \\d+\\s*$",
            Pattern.MULTILINE,
        )

        private val hostmask = Pattern.compile(
            "^(.+)@((?:[0-9a-z._-]+)|(?:\\[[a-f:0-9]+(?:%[-_.a-z0-9]+)?\\]))(?::(\\d+))?\$",
            Pattern.CASE_INSENSITIVE,
        )

        @JvmStatic
        fun getProtocolName(): String = PROTOCOL

        @JvmStatic
        fun getUri(input: String): Uri? {
            val matcher = hostmask.matcher(input)

            if (!matcher.matches()) {
                return null
            }

            val sb = StringBuilder()

            sb.append(PROTOCOL)
                .append("://")
                .append(Uri.encode(matcher.group(1)))
                .append('@')
                .append(Uri.encode(matcher.group(2)))

            val portString = matcher.group(3)
            var port = DEFAULT_PORT
            if (portString != null) {
                try {
                    port = portString.toInt()
                    if (port !in 1..65535) {
                        port = DEFAULT_PORT
                    }
                } catch (_: NumberFormatException) {
                    // Keep the default port
                }
            }

            if (port != DEFAULT_PORT) {
                sb.append(':')
                    .append(port)
            }

            sb.append("/#")
                .append(Uri.encode(input))

            return sb.toString().toUri()
        }

        @JvmStatic
        fun getFormatHint(context: Context): String = String.format(
            "%s@%s:%s",
            context.getString(R.string.format_username),
            context.getString(R.string.format_hostname),
            context.getString(R.string.format_port),
        )
    }
}
