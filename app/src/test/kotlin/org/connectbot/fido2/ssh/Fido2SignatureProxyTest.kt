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

package org.connectbot.fido2.ssh

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.connectbot.ctap2.Fido2Algorithm
import org.connectbot.ctap2.Fido2Result
import org.connectbot.ctap2.Fido2SignatureResult
import org.connectbot.data.entity.Fido2Transport
import org.connectbot.fido2.Fido2Manager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.mockito.Answers
import org.mockito.Mockito.mock
import org.mockito.stubbing.Answer
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class Fido2SignatureProxyTest {
    @Test
    fun signsUsingConfiguredTransportAndEncodesAlgorithmSpecificSignatures() = runTest {
        var response: Fido2Result<Fido2SignatureResult> = Fido2Result.Error("not set")
        val manager = mock(
            Fido2Manager::class.java,
            Answer { call ->
                when (call.method.name) {
                    "signSshChallenge" -> response
                    else -> Answers.RETURNS_DEFAULTS.answer(call)
                }
            },
        )
        for (transport in Fido2Transport.entries) {
            for (algorithm in Fido2Algorithm.entries) {
                val result = Fido2SignatureResult(ByteArray(37).apply { this[32] = 1 }, if (algorithm == Fido2Algorithm.EDDSA) ByteArray(64) else byteArrayOf(0x30, 6, 2, 1, 1, 2, 1, 2), 1)
                response = Fido2Result.Success(result)
                val proxy = Fido2SignatureProxy(byteArrayOf(1), "ssh:", algorithm, "1234", transport, manager)
                val expected = if (algorithm == Fido2Algorithm.EDDSA) SkEd25519Verify.encodeSignature(result) else SkEcdsaVerify.encodeSignature(result)
                assertArrayEquals(expected, proxy.sign(byteArrayOf(2), "SHA-256"))
                for (error in listOf(Fido2Result.PinInvalid(null), Fido2Result.PinInvalid(3), Fido2Result.PinLocked("locked"), Fido2Result.Error("failed"), Fido2Result.PinRequired(null))) {
                    response = error
                    try {
                        proxy.sign(byteArrayOf(2), "SHA-256")
                        fail("Signing must report hardware failure")
                    } catch (e: IOException) {
                        assertTrue(e.message!!.startsWith("FIDO2"))
                    }
                }
            }
        }
    }

    private fun recordingManager(
        calls: MutableList<Pair<String?, Boolean>>,
        responses: ArrayDeque<Fido2Result<Fido2SignatureResult>>,
    ): Fido2Manager = mock(
        Fido2Manager::class.java,
        Answer { call ->
            when (call.method.name) {
                "signSshChallenge" -> {
                    calls.add(call.getArgument<String?>(3) to call.getArgument<Boolean>(6))
                    responses.removeFirst()
                }

                else -> Answers.RETURNS_DEFAULTS.answer(call)
            }
        },
    )

    private val signature = Fido2SignatureResult(ByteArray(37).apply { this[32] = 1 }, ByteArray(64), 1)

    @Test
    fun touchOnlyKeyAsksForPinWhenSecurityKeyRequiresIt() = runTest {
        val calls = mutableListOf<Pair<String?, Boolean>>()
        val manager = recordingManager(calls, ArrayDeque(listOf(Fido2Result.PinRequired(null), Fido2Result.Success(signature))))
        var prompts = 0
        val proxy = Fido2SignatureProxy(
            byteArrayOf(1),
            "ssh:",
            Fido2Algorithm.EDDSA,
            pin = null,
            transport = Fido2Transport.USB,
            fido2Manager = manager,
            userPresence = false,
            requestPin = {
                prompts++
                "4321"
            },
        )

        assertArrayEquals(SkEd25519Verify.encodeSignature(signature), proxy.sign(byteArrayOf(2), "SHA-256"))
        assertEquals(1, prompts)
        assertEquals(listOf<Pair<String?, Boolean>>(null to false, "4321" to false), calls)
    }

    @Test
    fun touchOnlyKeySignsWithoutPromptingWhenNoPinIsNeeded() = runTest {
        val calls = mutableListOf<Pair<String?, Boolean>>()
        val manager = recordingManager(calls, ArrayDeque(listOf(Fido2Result.Success(signature))))
        val proxy = Fido2SignatureProxy(
            byteArrayOf(1),
            "ssh:",
            Fido2Algorithm.EDDSA,
            pin = null,
            transport = Fido2Transport.NFC,
            fido2Manager = manager,
            requestPin = { throw AssertionError("PIN must not be requested") },
        )

        proxy.sign(byteArrayOf(2), "SHA-256")
        assertEquals(listOf<Pair<String?, Boolean>>(null to true), calls)
    }

    @Test
    fun cancellingLatePinPromptFailsWithoutRetrying() = runTest {
        val calls = mutableListOf<Pair<String?, Boolean>>()
        val manager = recordingManager(calls, ArrayDeque(listOf(Fido2Result.PinRequired(null))))
        val proxy = Fido2SignatureProxy(
            byteArrayOf(1),
            "ssh:",
            Fido2Algorithm.ES256,
            pin = null,
            transport = Fido2Transport.USB,
            fido2Manager = manager,
            requestPin = { null },
        )

        try {
            proxy.sign(byteArrayOf(2), "SHA-256")
            fail("Cancelled PIN entry must fail")
        } catch (e: IOException) {
            assertEquals("FIDO2 PIN entry cancelled", e.message)
        }
        assertEquals(1, calls.size)
    }
}
