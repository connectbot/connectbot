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

package org.connectbot

import android.content.Context
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import org.connectbot.data.entity.Host
import org.connectbot.sshlib.AlgorithmCategory
import org.connectbot.sshlib.AlgorithmPolicyWarning
import org.connectbot.sshlib.AlgorithmPolicyWarningReason
import org.connectbot.sshlib.ConnectionInfo
import org.connectbot.transport.SshPolicyDetails
import org.connectbot.ui.components.ConnectionInfoDialog
import org.connectbot.ui.screens.console.ConnectionDetails
import org.connectbot.ui.screens.console.ConnectionStatus
import org.connectbot.ui.screens.console.PortForwardDetails
import org.connectbot.util.HostConstants
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConnectionInfoDialogTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val ssh = ConnectionInfo("mlkem768x25519-sha256", "ssh-ed25519", "chacha20-poly1305@openssh.com", "aes256-ctr", null, "hmac-sha2-256")
    private val details = ConnectionDetails(Host(hostname = "server.example", username = "user"), ConnectionStatus.CONNECTED, "192.0.2.1", ssh)

    private fun show(details: ConnectionDetails, onDismiss: () -> Unit = {}) {
        compose.setContent { MaterialTheme { ConnectionInfoDialog(details, onDismiss) } }
    }

    private fun scrollTo(text: String) {
        compose.onNodeWithTag("connection-info-fields").performScrollToNode(hasText(text))
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    private fun assertChip(algorithm: String, badge: String) {
        scrollTo(algorithm)
        compose.onNode(hasText(algorithm) and hasText(badge)).assertIsDisplayed()
    }

    @Test
    fun mixedConnection_labelsEachAlgorithmIndependently() {
        show(details)
        assertChip(ssh.kexAlgorithm, "PQ Hybrid")
        assertChip(ssh.serverHostKeyAlgorithm, "Classical")
    }

    @Test
    fun hybridHostKey_doesNotDependOnKeyExchange() {
        val negotiated = ssh.copy(kexAlgorithm = "curve25519-sha256", serverHostKeyAlgorithm = "ssh-mldsa44-ed25519")
        show(details.copy(ssh = negotiated))
        assertChip(negotiated.kexAlgorithm, "Classical")
        assertChip(negotiated.serverHostKeyAlgorithm, "PQ Hybrid")
    }

    @Test
    fun moshBootstrap_showsBothHybridChips() {
        val negotiated = ssh.copy(kexAlgorithm = "sntrup761x25519-sha512@openssh.com", serverHostKeyAlgorithm = "ssh-mldsa87-p384")
        show(details.copy(host = details.host.copy(protocol = "mosh"), ssh = negotiated))
        assertChip(negotiated.kexAlgorithm, "PQ Hybrid")
        assertChip(negotiated.serverHostKeyAlgorithm, "PQ Hybrid")
    }

    @Test
    fun purePostQuantumAlgorithms_areNotLabeledHybrid() {
        val negotiated = ssh.copy(kexAlgorithm = "mlkem768-sha256", serverHostKeyAlgorithm = "ssh-mldsa-65")
        show(details.copy(ssh = negotiated))
        assertChip(negotiated.kexAlgorithm, "Post-quantum")
        assertChip(negotiated.serverHostKeyAlgorithm, "Post-quantum")
    }

    @Test
    fun unknownAlgorithms_showNamesWithoutChips() {
        val negotiated = ssh.copy(kexAlgorithm = "mlkem-future@example.com", serverHostKeyAlgorithm = "ssh-mldsa-unknown")
        show(details.copy(ssh = negotiated))
        scrollTo(negotiated.kexAlgorithm)
        scrollTo(negotiated.serverHostKeyAlgorithm)
        compose.onNodeWithText("PQ Hybrid").assertDoesNotExist()
        compose.onNodeWithText("Post-quantum").assertDoesNotExist()
        compose.onNodeWithText("Classical").assertDoesNotExist()
    }

    @Test
    fun showsHostAndNegotiatedAlgorithmsWithIntegratedMac() {
        show(details)
        compose.onNodeWithText("server.example").assertIsDisplayed()
        scrollTo("mlkem768x25519-sha256")
        scrollTo("chacha20-poly1305@openssh.com")
        scrollTo("Integrated with encryption")
        scrollTo("hmac-sha2-256")
        compose.onNodeWithText("Post-quantum key exchange").assertDoesNotExist()
        compose.onNodeWithText("Yes").assertDoesNotExist()
    }

    @Test
    fun retainedFingerprintsAreShownWithTheHostKey() {
        val fingerprints = "SHA256:abcdefghijklmnopqrstuvwxyz0123456789abcdefg\nMD5:00:11:22:33:44:55:66:77:88:99:aa:bb:cc:dd:ee:ff"
        show(details.copy(status = ConnectionStatus.DISCONNECTED, hostFingerprints = fingerprints))
        scrollTo("Server host key fingerprints")
        scrollTo(fingerprints)
    }

    @Test
    fun lastRekeyAppearsWhenConnectionDetailsRefresh() {
        val current = mutableStateOf(details)
        compose.setContent { MaterialTheme { ConnectionInfoDialog(current.value) {} } }
        scrollTo("Key exchange")
        compose.onNodeWithText("Last rekey").assertDoesNotExist()
        val time = 1_700_000_000_000L
        val flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME
        compose.runOnIdle { current.value = details.copy(lastRekeyAtEpochMillis = time) }
        scrollTo("Last rekey")
        scrollTo(DateUtils.formatDateTime(compose.activity, time, flags))
    }

    @Test
    fun missingNegotiation_isExplained() {
        show(details.copy(ssh = null))
        scrollTo("SSH negotiation details are not available.")
        compose.onNodeWithText("Server host key fingerprints").assertDoesNotExist()
    }

    @Test
    fun moshDetails_areLabeledAsSshBootstrap() {
        show(details.copy(host = details.host.copy(protocol = "mosh")))
        compose.onNodeWithText("SSH port").assertIsDisplayed()
        scrollTo("SSH bootstrap details")
    }

    @Test
    fun nonSshConnection_showsConnectionWithoutNegotiationSection() {
        show(details.copy(host = details.host.copy(protocol = "telnet"), ssh = null))
        compose.onNodeWithText("TELNET").assertIsDisplayed()
        compose.onNodeWithText("SSH negotiation details").assertDoesNotExist()
    }

    @Test
    fun disconnectedConnection_showsStatusAndRetainedDetails() {
        show(details.copy(status = ConnectionStatus.DISCONNECTED))
        scrollTo("Disconnected")
        scrollTo("mlkem768x25519-sha256")
    }

    @Test
    fun closeDismissesPanel() {
        var dismissed = false
        show(details) { dismissed = true }
        compose.onNodeWithText("Close").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun remoteForward_showsAssignedPortSeparatelyFromConfiguredSource() {
        val forward = PortForwardDetails("Database tunnel", HostConstants.PORTFORWARD_REMOTE, "localhost", 0, "database.example", 5432, 41234, true)
        show(details.copy(portForwards = listOf(forward)))
        scrollTo("Port forwards")
        scrollTo("Database tunnel")
        scrollTo("Remote")
        scrollTo("localhost:0")
        scrollTo("41234")
        scrollTo("Active")
        scrollTo("database.example:5432")
    }

    @Test
    fun ipv6ForwardDestination_isShownInBrackets() {
        val forward = PortForwardDetails("SSH over IPv6", HostConstants.PORTFORWARD_LOCAL, "localhost", 2222, "::1", 22, 2222, true)
        show(details.copy(portForwards = listOf(forward)))
        scrollTo("[::1]:22")
    }

    @Test
    fun dynamicForwardWithoutListener_showsInactiveAndNotBound() {
        val forward = PortForwardDetails("SOCKS proxy", HostConstants.PORTFORWARD_DYNAMIC5, "localhost", 1080, null, 0, null, false)
        show(details.copy(portForwards = listOf(forward)))
        scrollTo("SOCKS proxy")
        scrollTo("Dynamic (SOCKS)")
        scrollTo("Not bound")
        scrollTo("Inactive")
        compose.onNodeWithText("Destination").assertDoesNotExist()
    }

    @Test
    fun moshRetainsPolicyWarningsAfterSshBootstrap() {
        val warning = AlgorithmPolicyWarning(AlgorithmCategory.KEX, "future@example.com", AlgorithmPolicyWarningReason.UNSUPPORTED)
        val policy = SshPolicyDetails("jump", "CUSTOM", 3072, 2048, listOf(warning))
        show(details.copy(host = details.host.copy(protocol = "mosh"), cryptoPolicies = listOf(policy)))
        scrollTo("Cryptographic policy — jump")
        scrollTo("RSA: 3072 bits; finite-field DH: 2048 bits")
        scrollTo("Warning — jump: Key exchange algorithms: future@example.com skipped (not implemented by this library).")
    }

    @Test
    fun unknownPolicyAndMissingLimitsStillShowFailureDetails() {
        val policy = SshPolicyDetails("destination", "NEW-POLICY", error = "No usable host keys")
        show(details.copy(cryptoPolicies = listOf(policy)))
        scrollTo("NEW-POLICY")
        scrollTo("No usable host keys")
        compose.onNodeWithText("Minimum key sizes").assertDoesNotExist()
    }

    @Test
    fun partiallyAvailableLimitsAreNotDisplayedAsCompleteRequirements() {
        val policy = SshPolicyDetails("destination", "DEFAULT", minimumRsaBits = 3072)
        show(details.copy(cryptoPolicies = listOf(policy)))
        scrollTo("Cryptographic policy — destination")
        compose.onNodeWithText("Minimum key sizes").assertDoesNotExist()
    }

    @Test
    fun diagnosticWarningsExplainAllRuntimeFilteringReasons() {
        val warnings = listOf(
            AlgorithmPolicyWarning(AlgorithmCategory.CIPHER, "cipher", AlgorithmPolicyWarningReason.UNAVAILABLE),
            AlgorithmPolicyWarning(AlgorithmCategory.KEX, "diffie-hellman-group14-sha256", AlgorithmPolicyWarningReason.DH_TOO_SMALL),
            AlgorithmPolicyWarning(AlgorithmCategory.PUBKEY, "key", AlgorithmPolicyWarningReason.RSA_TOO_SMALL),
        )
        val policy = SshPolicyDetails("destination", "LEGACY", warnings = warnings)
        show(details.copy(cryptoPolicies = listOf(policy)))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val messages = listOf(
            R.string.crypto_category_cipher to R.string.crypto_reason_unavailable,
            R.string.crypto_category_kex to R.string.crypto_reason_dh_small,
            R.string.crypto_category_pubkey to R.string.crypto_reason_rsa_small,
        )
        warnings.zip(messages).forEach { (warning, resources) ->
            scrollTo(context.getString(R.string.crypto_connection_warning, "destination", context.getString(resources.first), warning.algorithm, context.getString(resources.second)))
        }
    }
}
